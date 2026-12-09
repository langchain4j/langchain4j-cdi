package dev.langchain4j.cdi.aiservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.cdi.spi.RegisterAIService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import dev.langchain4j.guardrail.config.OutputGuardrailsConfig;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderResult;
import dev.langchain4j.service.tool.search.ToolSearchStrategy;
import dev.langchain4j.service.tool.search.simple.SimpleToolSearchStrategy;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Tests the builder settings that {@code @RegisterAIService} names as CDI beans. */
class AiServiceSettingsTest {

    public static class Ping {

        @Tool("Pings")
        public String ping() {
            return "pong";
        }
    }

    public static class AlwaysRetry implements OutputGuardrail {

        @Override
        public OutputGuardrailResult validate(AiMessage responseFromLLM) {
            return retry("try again");
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(systemMessageTransformerName = "transformer")
    interface TransformingService {

        @dev.langchain4j.service.SystemMessage("be brief")
        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            toolProviderName = "firstTools",
            toolProviderNames = {"secondTools", "missingTools"})
    interface ProvidedToolsService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, hallucinatedToolNameStrategyName = "unknownTool")
    interface HallucinationService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, toolSearchStrategyName = "toolSearch")
    interface SearchingService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, toolSearchStrategyName = "#default")
    interface DefaultSearchingService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            hallucinatedToolNameStrategyName = "#default",
            toolProviderName = "missingTools",
            systemMessageTransformerName = "#default")
    interface UnresolvableService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Ping.class, toolProviderName = "moreTools")
    interface OverlappingService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            outputGuardrails = {AlwaysRetry.class},
            outputGuardrailsConfigName = "fourAttempts")
    interface GuardedService {

        String chat(String message);
    }

    @Test
    void transformsTheSystemMessageWithAUnaryOperator() {
        UnaryOperator<String> shout = message -> message.toUpperCase() + "!";
        Instance<Object> lookup = lookup(AiServiceSettingsTest::systemMessageOf);
        bind(lookup, "transformer", shout);

        assertEquals(
                "BE BRIEF!",
                CommonAIServiceCreator.create(lookup, TransformingService.class).chat("hi"));
    }

    @Test
    void transformsTheSystemMessageWithABiFunction() {
        BiFunction<String, InvocationContext, String> withContext =
                (message, context) -> message + (context != null ? " [context]" : "");
        Instance<Object> lookup = lookup(AiServiceSettingsTest::systemMessageOf);
        bind(lookup, "transformer", withContext);

        assertEquals(
                "be brief [context]",
                CommonAIServiceCreator.create(lookup, TransformingService.class).chat("hi"));
    }

    @Test
    void usesEveryResolvableToolProvider() {
        List<String> executed = new CopyOnWriteArrayList<>();
        Instance<Object> lookup = lookup(request -> request.messages().size() == 1
                ? AiMessage.from(toolRequest("1", "first"), toolRequest("2", "second"))
                : AiMessage.from("done"));
        Instance<ToolProvider> firstTools = resolvable(toolProvider("first", executed));
        doReturn(firstTools).when(lookup).select(ToolProvider.class, NamedLiteral.of("firstTools"));
        bind(lookup, "secondTools", toolProvider("second", executed));

        assertEquals(
                "done",
                CommonAIServiceCreator.create(lookup, ProvidedToolsService.class)
                        .chat("hi"));
        assertEquals(List.of("first", "second"), executed.stream().sorted().toList());
    }

    @Test
    void usesTheHallucinatedToolNameStrategy() {
        List<String> unknownTools = new CopyOnWriteArrayList<>();
        Function<ToolExecutionRequest, ToolExecutionResultMessage> unknownTool = request -> {
            unknownTools.add(request.name());
            return ToolExecutionResultMessage.from(request, "there is no such tool");
        };
        Instance<Object> lookup = lookup(request ->
                request.messages().size() == 1 ? AiMessage.from(toolRequest("1", "teleport")) : AiMessage.from("done"));
        bind(lookup, "unknownTool", unknownTool);

        assertEquals(
                "done",
                CommonAIServiceCreator.create(lookup, HallucinationService.class)
                        .chat("hi"));
        assertEquals(List.of("teleport"), unknownTools);
    }

    @Test
    void offersOnlyTheToolSearchToolsFirst() {
        List<List<String>> offeredTools = new CopyOnWriteArrayList<>();
        Instance<Object> lookup = lookup(request -> {
            offeredTools.add(request.toolSpecifications().stream()
                    .map(ToolSpecification::name)
                    .toList());
            return AiMessage.from("done");
        });
        bind(lookup, "toolSearch", new SimpleToolSearchStrategy());

        assertEquals(
                "done",
                CommonAIServiceCreator.create(lookup, SearchingService.class).chat("hi"));
        assertFalse(offeredTools.get(0).isEmpty());
        assertFalse(offeredTools.get(0).contains("ping"), offeredTools.toString());
    }

    @Test
    void defaultSelectsTheDefaultBeanOfTheType() {
        List<List<String>> offeredTools = new CopyOnWriteArrayList<>();
        Instance<Object> lookup = lookup(request -> {
            offeredTools.add(request.toolSpecifications().stream()
                    .map(ToolSpecification::name)
                    .toList());
            return AiMessage.from("done");
        });
        Instance<ToolSearchStrategy> toolSearch = resolvable(new SimpleToolSearchStrategy());
        doReturn(toolSearch).when(lookup).select(ToolSearchStrategy.class);

        assertEquals(
                "done",
                CommonAIServiceCreator.create(lookup, DefaultSearchingService.class)
                        .chat("hi"));
        assertFalse(offeredTools.get(0).contains("ping"), offeredTools.toString());
    }

    @Test
    void logsTheBeansThatCannotBeResolved() {
        Instance<Object> lookup = lookup(AiServiceSettingsTest::systemMessageOf);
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
        List<Logger> loggers = List.of(
                Logger.getLogger(CdiLookupHelper.class.getName()), Logger.getLogger(AiServiceSettings.class.getName()));
        loggers.forEach(logger -> logger.addHandler(handler));
        try {
            CommonAIServiceCreator.create(lookup, UnresolvableService.class);
        } finally {
            loggers.forEach(logger -> logger.removeHandler(handler));
        }

        assertTrue(
                records.stream()
                        .anyMatch(r -> r.getMessage().startsWith("toolProviderName")
                                && List.of(r.getParameters()).contains("missingTools")),
                records.toString());
        assertTrue(
                records.stream()
                        .anyMatch(r -> r.getMessage().contains("#default")
                                && List.of(r.getParameters()).contains("hallucinatedToolNameStrategyName")),
                records.toString());
        assertTrue(
                records.stream()
                        .anyMatch(r -> r.getMessage().contains("does not support ''#default''")
                                && List.of(r.getParameters()).contains("systemMessageTransformerName")),
                records.toString());
    }

    @Test
    void warnsWhenBothToolProvidersAndToolsAreConfigured() {
        Instance<Object> lookup = lookup(AiServiceSettingsTest::systemMessageOf);
        Instance<ToolProvider> moreTools = resolvable(toolProvider("other", new CopyOnWriteArrayList<>()));
        doReturn(moreTools).when(lookup).select(ToolProvider.class, NamedLiteral.of("moreTools"));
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
        Logger logger = Logger.getLogger(AiServiceSettings.class.getName());
        logger.addHandler(handler);
        try {
            CommonAIServiceCreator.create(lookup, OverlappingService.class);
        } finally {
            logger.removeHandler(handler);
        }

        assertTrue(
                records.stream()
                        .anyMatch(r -> r.getMessage().startsWith("Both tool providers and tools")
                                && List.of(r.getParameters()).contains("OverlappingService")),
                records.toString());
    }

    @Test
    void retriesAsTheOutputGuardrailsConfigSays() {
        AtomicInteger calls = new AtomicInteger();
        Instance<Object> lookup = lookup(request -> {
            calls.incrementAndGet();
            return AiMessage.from("rejected");
        });
        bind(
                lookup,
                "fourAttempts",
                OutputGuardrailsConfig.builder().maxRetries(4).build());
        GuardedService service = CommonAIServiceCreator.create(lookup, GuardedService.class);

        assertThrows(RuntimeException.class, () -> service.chat("hi"));
        assertEquals(4, calls.get());
    }

    @Test
    void ignoresABeanOfTheWrongType() {
        Instance<Object> lookup = lookup(AiServiceSettingsTest::systemMessageOf);
        bind(lookup, "transformer", "not a transformer");

        assertEquals(
                "be brief",
                CommonAIServiceCreator.create(lookup, TransformingService.class).chat("hi"));
    }

    private static AiMessage systemMessageOf(ChatRequest request) {
        return AiMessage.from(request.messages().stream()
                .filter(SystemMessage.class::isInstance)
                .map(message -> ((SystemMessage) message).text())
                .findFirst()
                .orElse("no system message"));
    }

    private static ToolExecutionRequest toolRequest(String id, String name) {
        return ToolExecutionRequest.builder().id(id).name(name).arguments("{}").build();
    }

    private static ToolProvider toolProvider(String toolName, List<String> executed) {
        ToolSpecification specification =
                ToolSpecification.builder().name(toolName).description(toolName).build();
        ToolExecutor executor = (request, memoryId) -> {
            executed.add(toolName);
            return "ok";
        };
        return request -> new ToolProviderResult(Map.of(specification, executor));
    }

    /** A lookup where only the beans bound by the test, the ping tool and the default chat model are resolvable. */
    @SuppressWarnings("unchecked")
    private static Instance<Object> lookup(Function<ChatRequest, AiMessage> answers) {
        Instance<Object> unresolvable = mock(Instance.class);
        Instance<Object> lookup = mock(
                Instance.class,
                invocation -> invocation.getMethod().getName().equals("select")
                        ? unresolvable
                        : RETURNS_DEFAULTS.answer(invocation));
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(answers.apply(request)).build();
            }
        };
        Instance<ChatModel> chatModel = resolvable(model);
        doReturn(chatModel).when(lookup).select(ChatModel.class);
        Instance<Ping> ping = resolvable(new Ping());
        doReturn(ping).when(lookup).select(Ping.class);
        return lookup;
    }

    private static void bind(Instance<Object> lookup, String name, Object bean) {
        Instance<Object> instance = resolvable(bean);
        doReturn(instance).when(lookup).select(Object.class, NamedLiteral.of(name));
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> resolvable(T bean) {
        Instance<T> instance = mock(Instance.class);
        when(instance.isResolvable()).thenReturn(true);
        when(instance.get()).thenReturn(bean);
        return instance;
    }
}
