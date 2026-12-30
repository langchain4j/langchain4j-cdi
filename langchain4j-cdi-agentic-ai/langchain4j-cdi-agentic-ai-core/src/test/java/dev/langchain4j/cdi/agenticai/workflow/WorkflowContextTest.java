package dev.langchain4j.cdi.agenticai.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadataReader;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.context.spi.Contextual;
import jakarta.enterprise.context.spi.CreationalContext;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The context on its own, with hand-made contextuals: what a container cannot easily be made to do. */
class WorkflowContextTest {

    @Agent
    static class AnyAgent {
        @Trigger
        void onText(String text) {}
    }

    private static final AgentMetadata AGENT = AgentMetadataReader.read(AnyAgent.class);

    /** A contextual that counts, and whose creation and destruction can be given a side effect. */
    private static final class Counting implements Contextual<Object> {
        private final String name;
        private final List<String> log;
        private Supplier<Object> onCreate = Object::new;
        private Runnable onDestroy = () -> {};

        Counting(String name, List<String> log) {
            this.name = name;
            this.log = log;
        }

        @Override
        public Object create(CreationalContext<Object> creationalContext) {
            log.add("create " + name);
            return onCreate.get();
        }

        @Override
        public void destroy(Object instance, CreationalContext<Object> creationalContext) {
            log.add("destroy " + name);
            onDestroy.run();
        }
    }

    private static final class NoCreationalContext implements CreationalContext<Object> {
        @Override
        public void push(Object incompleteInstance) {}

        @Override
        public void release() {}
    }

    private final WorkflowContext context = new WorkflowContext();
    private final List<String> log = new ArrayList<>();
    private final List<WorkflowRun> started = new ArrayList<>();

    private WorkflowRun begin() {
        WorkflowRun run = WorkflowContext.begin(AGENT, "event");
        started.add(0, run);
        return run;
    }

    @AfterEach
    void endWhatIsLeft() {
        for (WorkflowRun run : started) {
            if (WorkflowContext.currentRun().filter(run::equals).isPresent()) {
                WorkflowContext.end(run);
            }
        }
        assertThat(WorkflowContext.currentRun()).isEmpty();
    }

    @Test
    void theContextIsActiveOnlyWhileARunIsInProgress() {
        Counting bean = new Counting("bean", log);
        assertThat(context.isActive()).isFalse();
        assertThatThrownBy(() -> context.get(bean)).isInstanceOf(ContextNotActiveException.class);
        assertThatThrownBy(() -> context.get(bean, new NoCreationalContext()))
                .isInstanceOf(ContextNotActiveException.class);
        assertThatThrownBy(() -> context.destroy(bean)).isInstanceOf(ContextNotActiveException.class);

        WorkflowRun run = begin();

        assertThat(context.isActive()).isTrue();
        assertThat(WorkflowContext.currentRun()).contains(run);
        WorkflowContext.end(run);
        assertThat(context.isActive()).isFalse();
    }

    @Test
    void anInstanceIsCreatedOnceForARunAndDestroyedWithIt() {
        Counting bean = new Counting("bean", log);
        WorkflowRun run = begin();

        assertThat(context.get(bean)).isNull();
        assertThat(context.get(bean, null)).isNull();
        Object instance = context.get(bean, new NoCreationalContext());
        assertThat(context.get(bean, new NoCreationalContext())).isSameAs(instance);
        assertThat(context.get(bean)).isSameAs(instance);
        WorkflowContext.end(run);

        assertThat(log).containsExactly("create bean", "destroy bean");
    }

    @Test
    void anInstanceCanBeDestroyedBeforeTheEndOfTheRun() {
        Counting bean = new Counting("bean", log);
        WorkflowRun run = begin();
        Object first = context.get(bean, new NoCreationalContext());

        context.destroy(bean);
        Object second = context.get(bean, new NoCreationalContext());
        WorkflowContext.end(run);

        assertThat(second).isNotSameAs(first);
        assertThat(log).containsExactly("create bean", "destroy bean", "create bean", "destroy bean");
    }

    @Test
    void eachRunOfAThreadHasItsOwnInstances() {
        Counting bean = new Counting("bean", log);
        WorkflowRun outer = begin();
        Object outerInstance = context.get(bean, new NoCreationalContext());

        WorkflowRun inner = begin();
        Object innerInstance = context.get(bean, new NoCreationalContext());
        WorkflowContext.end(inner);

        assertThat(innerInstance).isNotSameAs(outerInstance);
        assertThat(WorkflowContext.currentRun()).contains(outer);
        assertThat(context.get(bean)).isSameAs(outerInstance);
        assertThat(log).containsExactly("create bean", "create bean", "destroy bean");
    }

    @Test
    void onlyTheRunInProgressCanBeEnded() {
        WorkflowRun outer = begin();
        begin();

        assertThatThrownBy(() -> WorkflowContext.end(outer)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void instancesAreDestroyedInTheOrderTheyWereCreatedAndOneThatFailsDoesNotStopTheOthers() {
        Counting first = new Counting("first", log);
        Counting second = new Counting("second", log);
        Counting third = new Counting("third", log);
        second.onDestroy = () -> {
            throw new IllegalStateException("cannot be destroyed");
        };
        WorkflowRun run = begin();
        context.get(first, new NoCreationalContext());
        context.get(second, new NoCreationalContext());
        context.get(third, new NoCreationalContext());

        WorkflowContext.end(run);

        assertThat(log)
                .containsExactly(
                        "create first",
                        "create second",
                        "create third",
                        "destroy first",
                        "destroy second",
                        "destroy third");
    }

    @Test
    void anErrorOfADestructionIsThrownOnceEveryInstanceIsDestroyed() {
        Counting first = new Counting("first", log);
        Counting second = new Counting("second", log);
        AssertionError error = new AssertionError("destruction failed");
        first.onDestroy = () -> {
            throw error;
        };
        WorkflowRun run = begin();
        context.get(first, new NoCreationalContext());
        context.get(second, new NoCreationalContext());

        assertThatThrownBy(() -> WorkflowContext.end(run)).isSameAs(error);

        assertThat(log).containsExactly("create first", "create second", "destroy first", "destroy second");
        assertThat(WorkflowContext.currentRun()).isEmpty();
    }

    @Test
    void anInstanceBroughtBackWhileTheRunEndsIsDestroyedToo() {
        Counting first = new Counting("first", log);
        Counting second = new Counting("second", log);
        boolean[] done = new boolean[1];
        // Destroying the second one uses the first one again, which is already destroyed
        second.onDestroy = () -> {
            if (!done[0]) {
                done[0] = true;
                context.get(first, new NoCreationalContext());
            }
        };
        WorkflowRun run = begin();
        context.get(first, new NoCreationalContext());
        context.get(second, new NoCreationalContext());

        WorkflowContext.end(run);

        assertThat(log)
                .containsExactly(
                        "create first",
                        "create second",
                        "destroy first",
                        "destroy second",
                        "create first",
                        "destroy first");
    }

    @Test
    void aBeanThatAsksForItselfWhileItIsCreatedEndsUpWithOneInstance() {
        Counting bean = new Counting("bean", log);
        Object[] nested = new Object[1];
        boolean[] reentered = new boolean[1];
        bean.onCreate = () -> {
            if (!reentered[0]) {
                reentered[0] = true;
                nested[0] = context.get(bean, new NoCreationalContext());
            }
            return new Object();
        };
        WorkflowRun run = begin();

        Object instance = context.get(bean, new NoCreationalContext());
        WorkflowContext.end(run);

        // The instance handed out first stays, the other one is destroyed at once
        assertThat(instance).isSameAs(nested[0]);
        assertThat(log).containsExactly("create bean", "create bean", "destroy bean", "destroy bean");
    }
}
