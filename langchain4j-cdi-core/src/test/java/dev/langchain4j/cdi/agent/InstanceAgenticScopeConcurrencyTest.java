package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.SuspendedResponse;
import dev.langchain4j.agentic.scope.ResultWithAgenticScope;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Instance;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** Tests the calls made at the same time on one instance of an agent that keeps its agentic scope between them. */
@Timeout(30)
class InstanceAgenticScopeConcurrencyTest {

    private static final String HELD = "held";

    private final List<String> steps = new CopyOnWriteArrayList<>();
    private final CountDownLatch holding = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final Instance<Object> lookup = lookup();

    public class Draft {
        @Agent(name = "draft", description = "Drafts", outputKey = "draft")
        public String draft(@V("topic") String topic) {
            steps.add("draft " + topic);
            return "draft of " + topic;
        }
    }

    /** Does not end for the topic {@link #HELD} until the test releases it. */
    public class Edit {
        @Agent(name = "edit", description = "Edits", outputKey = "text")
        public String edit(@V("topic") String topic, @V("draft") String draft) throws InterruptedException {
            steps.add("edit " + topic);
            if (topic.equals(HELD)) {
                holding.countDown();
                assertTrue(release.await(20, TimeUnit.SECONDS));
            }
            return "edited " + draft;
        }
    }

    public static class AskHuman {
        @Agent(name = "askHuman", description = "Asks", outputKey = "draft")
        public Object ask() {
            return new SuspendedResponse<String>("question");
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = {"draft", "edit"},
            outputKey = "text")
    public interface Article {
        String write(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = {"draft", "edit"},
            outputKey = "text")
    interface UserArticle {
        String write(@MemoryId String user, @V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(scope = RequestScoped.class, subAgentNames = "article", outputKey = "text")
    interface Magazine {
        String publish(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = {"askHuman", "edit"},
            outputKey = "text")
    interface Interview {
        ResultWithAgenticScope<String> write(@V("topic") String topic);
    }

    @BeforeEach
    void bindSteps() {
        bind(lookup, "draft", new Draft());
        bind(lookup, "edit", new Edit());
        bind(lookup, "askHuman", new AskHuman());
    }

    @AfterEach
    void releaseHeldCall() {
        release.countDown();
    }

    @Test
    void aCallWaitsForTheOneInProgressOnTheSameInstance() throws Exception {
        Article agent = CommonAgentCreator.create(lookup, Article.class);
        Call<String> first = startHeld(() -> agent.write(HELD));

        Call<String> second = start(() -> agent.write("other"));
        second.awaitBlockedOrDone();
        assertEquals(List.of("draft held", "edit held"), steps);
        release.countDown();

        assertEquals("edited draft of held", first.result());
        assertEquals("edited draft of other", second.result());
        assertEquals(List.of("draft held", "edit held", "draft other", "edit other"), steps);
    }

    @Test
    void otherInstancesAndMemoryIdsOfTheApplicationDoNotWait() throws Exception {
        Article agent = CommonAgentCreator.create(lookup, Article.class);
        UserArticle userAgent = CommonAgentCreator.create(lookup, UserArticle.class);
        startHeld(() -> agent.write(HELD));
        Call<String> ann = start(() -> userAgent.write("ann", HELD));
        ann.awaitBlockedOrDone();

        assertEquals(
                "edited draft of other",
                start(() -> CommonAgentCreator.create(lookup, Article.class).write("other"))
                        .result());
        assertEquals(
                "edited draft of bob",
                start(() -> userAgent.write("bob", "bob")).result());
    }

    /** It works on the agentic scope of its caller. */
    @Test
    void anAgentRunAsASubAgentDoesNotWaitForItsDirectCalls() throws Exception {
        Article article = CommonAgentCreator.create(lookup, Article.class);
        bind(lookup, "article", article);
        Magazine magazine = CommonAgentCreator.create(lookup, Magazine.class);
        startHeld(() -> article.write(HELD));

        assertEquals(
                "edited draft of news", start(() -> magazine.publish("news")).result());
    }

    @Test
    void aFailedCallLetsTheNextOneIn() throws Exception {
        Article agent = CommonAgentCreator.create(lookup, Article.class);

        assertThrows(RuntimeException.class, () -> agent.write(null));

        assertEquals("edited draft of other", start(() -> agent.write("other")).result());
    }

    @Test
    void aWaitingCallCanBeInterrupted() throws Exception {
        Article agent = CommonAgentCreator.create(lookup, Article.class);
        startHeld(() -> agent.write(HELD));
        Call<Boolean> waiting = start(() -> {
            assertThrows(IllegalStateException.class, () -> agent.write("other"));
            return Thread.currentThread().isInterrupted();
        });
        waiting.awaitBlockedOrDone();

        waiting.thread.interrupt();

        assertTrue(waiting.result(), "the thread stays interrupted");
        assertFalse(steps.contains("draft other"));
    }

    @Test
    void aResumedCallIsNotJoinedByAnother() throws Exception {
        Interview agent = CommonAgentCreator.create(lookup, Interview.class);
        ResultWithAgenticScope<String> suspended = agent.write(HELD);
        assertTrue(suspended.suspended());

        Call<ResultWithAgenticScope<String>> resumed = startHeld(() -> suspended.completePendingResponse("the answer"));
        Call<ResultWithAgenticScope<String>> other = start(() -> agent.write("other"));
        other.awaitBlockedOrDone();
        assertEquals(List.of("edit held"), steps);
        release.countDown();

        assertEquals("edited the answer", resumed.result().result());
        assertTrue(other.result().suspended());
    }

    private <T> Call<T> startHeld(Callable<T> body) throws InterruptedException {
        Call<T> call = start(body);
        assertTrue(holding.await(10, TimeUnit.SECONDS));
        return call;
    }

    private static <T> Call<T> start(Callable<T> body) {
        FutureTask<T> task = new FutureTask<>(body);
        Thread thread = new Thread(task);
        thread.setDaemon(true);
        thread.start();
        return new Call<>(thread, task);
    }

    private record Call<T>(Thread thread, FutureTask<T> task) {

        T result() throws Exception {
            return task.get(10, TimeUnit.SECONDS);
        }

        void awaitBlockedOrDone() throws InterruptedException {
            while (thread.getState() != Thread.State.WAITING
                    && thread.getState() != Thread.State.TIMED_WAITING
                    && !task.isDone()) {
                Thread.sleep(5);
            }
        }
    }
}
