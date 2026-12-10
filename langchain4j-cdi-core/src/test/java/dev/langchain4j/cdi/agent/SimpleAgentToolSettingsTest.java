package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agentic.Agent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

/** Tests the tool-loop settings of {@code @RegisterSimpleAgent}, with and without an {@code @Agent} method. */
class SimpleAgentToolSettingsTest {

    public static class Ping {

        final List<Thread> threads = new CopyOnWriteArrayList<>();

        @Tool("Pings")
        public String ping() {
            threads.add(Thread.currentThread());
            return "pong";
        }
    }

    public static class RecordingExecutor implements Executor {

        final AtomicInteger executions = new AtomicInteger();

        @Override
        public void execute(Runnable command) {
            executions.incrementAndGet();
            command.run();
        }
    }

    interface Pinger {

        String ping(String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            maxToolCallingRoundTrips = 2)
    public interface LimitedAgent extends Pinger {

        @Agent
        @UserMessage("Ping {{topic}}")
        String ping(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            maxToolCallingRoundTrips = 2)
    public interface LimitedAiService extends Pinger {

        @UserMessage("Ping {{topic}}")
        String ping(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            toolExecutorName = "toolExecutor")
    public interface ExecutorAgent extends Pinger {

        @Agent
        @UserMessage("Ping {{topic}}")
        String ping(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            toolExecutorName = "toolExecutor")
    public interface ExecutorAiService extends Pinger {

        @UserMessage("Ping {{topic}}")
        String ping(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            executeToolsConcurrently = true)
    public interface ConcurrentAgent extends Pinger {

        @Agent
        @UserMessage("Ping {{topic}}")
        String ping(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            executeToolsConcurrently = true)
    public interface ConcurrentAiService extends Pinger {

        @UserMessage("Ping {{topic}}")
        String ping(@V("topic") String topic);
    }

    @Test
    void agentMethod_stopsAfterMaxToolCallingRoundTrips() {
        assertStopsAfterTwoRoundTrips(LimitedAgent.class);
    }

    @Test
    void aiService_stopsAfterMaxToolCallingRoundTrips() {
        assertStopsAfterTwoRoundTrips(LimitedAiService.class);
    }

    @Test
    void agentMethod_runsTheToolsOnTheNamedExecutor() {
        assertRunsTheToolsOnTheNamedExecutor(ExecutorAgent.class);
    }

    @Test
    void aiService_runsTheToolsOnTheNamedExecutor() {
        assertRunsTheToolsOnTheNamedExecutor(ExecutorAiService.class);
    }

    @Test
    void agentMethod_runsTheToolsConcurrently() {
        assertRunsTheToolsOffTheCallingThread(ConcurrentAgent.class);
    }

    @Test
    void aiService_runsTheToolsConcurrently() {
        assertRunsTheToolsOffTheCallingThread(ConcurrentAiService.class);
    }

    private static void assertStopsAfterTwoRoundTrips(Class<? extends Pinger> agentClass) {
        Instance<Object> lookup = lookup();
        bind(lookup, "ping", new Ping());
        bindDefaultChatModel(lookup, call -> AiMessage.from(pingRequest("1")));
        Pinger agent = CommonAgentCreator.create(lookup, agentClass);

        RuntimeException exception = assertThrows(RuntimeException.class, () -> agent.ping("cdi"));

        assertTrue(messages(exception).contains("exceeded 2 tool calling round trips"), messages(exception));
    }

    private static void assertRunsTheToolsOnTheNamedExecutor(Class<? extends Pinger> agentClass) {
        Instance<Object> lookup = lookup();
        RecordingExecutor executor = new RecordingExecutor();
        bind(lookup, "ping", new Ping());
        bind(lookup, "toolExecutor", Executor.class, executor);
        bindDefaultChatModel(lookup, SimpleAgentToolSettingsTest::twoPingsThenDone);

        assertEquals("done", CommonAgentCreator.create(lookup, agentClass).ping("cdi"));
        assertEquals(2, executor.executions.get());
    }

    private static void assertRunsTheToolsOffTheCallingThread(Class<? extends Pinger> agentClass) {
        Instance<Object> lookup = lookup();
        Ping ping = new Ping();
        bind(lookup, "ping", ping);
        bindDefaultChatModel(lookup, SimpleAgentToolSettingsTest::twoPingsThenDone);

        assertEquals("done", CommonAgentCreator.create(lookup, agentClass).ping("cdi"));
        assertEquals(2, ping.threads.size());
        assertTrue(ping.threads.stream().noneMatch(thread -> thread == Thread.currentThread()));
    }

    /** The first answer of the model asks for two tool calls, the next one ends the conversation. */
    private static AiMessage twoPingsThenDone(int call) {
        return call == 1 ? AiMessage.from(pingRequest("1"), pingRequest("2")) : AiMessage.from("done");
    }

    private static ToolExecutionRequest pingRequest(String id) {
        return ToolExecutionRequest.builder()
                .id(id)
                .name("ping")
                .arguments("{}")
                .build();
    }

    @SuppressWarnings("unchecked")
    private static void bindDefaultChatModel(Instance<Object> lookup, Function<Integer, AiMessage> answers) {
        AtomicInteger calls = new AtomicInteger();
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder()
                        .aiMessage(answers.apply(calls.incrementAndGet()))
                        .build();
            }
        };
        Instance<ChatModel> chatModel = mock(Instance.class);
        when(chatModel.isResolvable()).thenReturn(true);
        when(chatModel.get()).thenReturn(model);
        doReturn(chatModel).when(lookup).select(ChatModel.class);
    }

    private static String messages(Throwable throwable) {
        StringBuilder messages = new StringBuilder();
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            messages.append(t.getMessage()).append('\n');
        }
        return messages.toString();
    }
}
