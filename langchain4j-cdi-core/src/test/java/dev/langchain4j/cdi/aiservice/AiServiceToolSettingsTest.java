package dev.langchain4j.cdi.aiservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.cdi.spi.RegisterAIService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Tests the tool-loop settings of {@code @RegisterAIService}. */
class AiServiceToolSettingsTest {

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

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, maxToolCallingRoundTrips = 2)
    interface LimitedService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, toolExecutorName = "toolExecutor")
    interface ExecutorService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, executeToolsConcurrently = true)
    interface ConcurrentService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, toolExecutorName = "missingExecutor")
    interface MissingExecutorService {

        String chat(String message);
    }

    @Test
    void stopsAfterMaxToolCallingRoundTrips() {
        Instance<Object> lookup = lookup(new Ping(), call -> AiMessage.from(pingRequest("1")));
        LimitedService service = CommonAIServiceCreator.create(lookup, LimitedService.class);

        RuntimeException exception = assertThrows(RuntimeException.class, () -> service.chat("ping"));

        assertTrue(exception.getMessage().contains("exceeded 2 tool calling round trips"), exception.getMessage());
    }

    @Test
    void runsTheToolsOnTheNamedExecutor() {
        Instance<Object> lookup = lookup(new Ping(), AiServiceToolSettingsTest::twoPingsThenDone);
        RecordingExecutor executor = new RecordingExecutor();
        Instance<Executor> executorInstance = resolvable(executor);
        doReturn(executorInstance).when(lookup).select(Executor.class, NamedLiteral.of("toolExecutor"));

        assertEquals(
                "done",
                CommonAIServiceCreator.create(lookup, ExecutorService.class).chat("ping"));
        assertEquals(2, executor.executions.get());
    }

    @Test
    void runsTheToolsConcurrently() {
        Ping ping = new Ping();
        Instance<Object> lookup = lookup(ping, AiServiceToolSettingsTest::twoPingsThenDone);

        assertEquals(
                "done",
                CommonAIServiceCreator.create(lookup, ConcurrentService.class).chat("ping"));
        assertEquals(2, ping.threads.size());
        assertTrue(ping.threads.stream().noneMatch(thread -> thread == Thread.currentThread()));
    }

    @Test
    void runsTheToolsAsDeclaredWhenTheNamedExecutorIsMissing() {
        Ping ping = new Ping();
        Instance<Object> lookup = lookup(ping, AiServiceToolSettingsTest::twoPingsThenDone);
        Logger logger = Logger.getLogger(CdiLookupHelper.class.getName());
        List<LogRecord> records = new CopyOnWriteArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(handler);
        try {
            assertEquals(
                    "done",
                    CommonAIServiceCreator.create(lookup, MissingExecutorService.class)
                            .chat("ping"));
        } finally {
            logger.removeHandler(handler);
        }

        // executeToolsConcurrently is false: the tools run sequentially, on the calling thread
        assertEquals(List.of(Thread.currentThread(), Thread.currentThread()), ping.threads);
        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING
                        && List.of(r.getParameters()).contains("missingExecutor")));
    }

    @Test
    void rejectsAMaxToolCallingRoundTripsThatIsNeitherTheDefaultNorPositive() {
        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> ToolLoopSettings.resolve(
                        lookup(new Ping(), call -> AiMessage.from("done")), 0, false, "", "Owner"));

        assertTrue(exception.getMessage().contains("Owner"), exception.getMessage());
        assertThrows(
                IllegalArgumentException.class,
                () -> ToolLoopSettings.resolve(
                        lookup(new Ping(), call -> AiMessage.from("done")), -2, false, "", "Owner"));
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

    /** A lookup where only the ping tool and the default chat model are resolvable. */
    @SuppressWarnings("unchecked")
    private static Instance<Object> lookup(Ping ping, Function<Integer, AiMessage> answers) {
        Instance<Object> unresolvable = mock(Instance.class);
        Instance<Object> lookup = mock(
                Instance.class,
                invocation -> invocation.getMethod().getName().equals("select")
                        ? unresolvable
                        : RETURNS_DEFAULTS.answer(invocation));
        AtomicInteger calls = new AtomicInteger();
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder()
                        .aiMessage(answers.apply(calls.incrementAndGet()))
                        .build();
            }
        };
        Instance<ChatModel> chatModel = resolvable(model);
        doReturn(chatModel).when(lookup).select(ChatModel.class);
        Instance<Ping> pingInstance = resolvable(ping);
        doReturn(pingInstance).when(lookup).select(Ping.class);
        return lookup;
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> resolvable(T bean) {
        Instance<T> instance = mock(Instance.class);
        when(instance.isResolvable()).thenReturn(true);
        when(instance.get()).thenReturn(bean);
        return instance;
    }
}
