package dev.langchain4j.cdi.aiservice;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.cdi.spi.RegisterAIService;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolErrorHandlerResult;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ToolErrorHandlersTest {

    private static final String TOOL_FAILURE = "database is down";

    private final Logger logger = Logger.getLogger(ToolErrorHandlers.class.getName());
    private final List<LogRecord> records = new ArrayList<>();
    private final Handler recordingHandler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    @BeforeEach
    void recordLogs() {
        logger.addHandler(recordingHandler);
    }

    @AfterEach
    void stopRecordingLogs() {
        logger.removeHandler(recordingHandler);
    }

    @SuppressWarnings("unchecked")
    @Test
    void resolve_installsRecommendedHandlersWithInfoTrace_whenNoneNamed() {
        Instance<Object> lookup = mock(Instance.class);

        ToolErrorHandlers handlers = ToolErrorHandlers.resolve(lookup, "", "", "MyService");

        assertNotNull(handlers.argumentsErrorHandler());
        assertNotNull(handlers.executionErrorHandler());
        assertEquals(2, countLogs(Level.INFO));
        assertTrue(records.stream().allMatch(record -> record.getMessage().contains("MyService")));
        verifyNoInteractions(lookup);
    }

    @SuppressWarnings("unchecked")
    @Test
    void resolve_usesNamedBeans_withoutTrace() {
        Instance<Object> lookup = mock(Instance.class);
        ToolArgumentsErrorHandler argumentsHandler = (error, context) -> ToolErrorHandlerResult.text("arguments");
        ToolExecutionErrorHandler executionHandler = (error, context) -> ToolErrorHandlerResult.text("execution");
        stubNamedBean(lookup, ToolArgumentsErrorHandler.class, "argsHandler", argumentsHandler);
        stubNamedBean(lookup, ToolExecutionErrorHandler.class, "execHandler", executionHandler);

        ToolErrorHandlers handlers = ToolErrorHandlers.resolve(lookup, "argsHandler", "execHandler", "MyService");

        assertSame(argumentsHandler, handlers.argumentsErrorHandler());
        assertSame(executionHandler, handlers.executionErrorHandler());
        assertTrue(records.isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void resolve_warnsAndInstallsRecommendedHandler_whenNamedBeanNotResolvable() {
        Instance<Object> lookup = mock(Instance.class);
        Instance<ToolExecutionErrorHandler> unresolvable = mock(Instance.class);
        when(lookup.select(ToolExecutionErrorHandler.class, NamedLiteral.of("missing")))
                .thenReturn(unresolvable);
        when(unresolvable.isResolvable()).thenReturn(false);

        ToolErrorHandlers handlers = ToolErrorHandlers.resolve(lookup, "", "missing", "MyService");

        assertNotNull(handlers.executionErrorHandler());
        assertEquals(1, countLogs(Level.WARNING));
        assertEquals(2, countLogs(Level.INFO));
    }

    public static class FailingTool {
        public FailingTool() {}

        @Tool
        public String lookUpOrder() {
            throw new IllegalStateException(TOOL_FAILURE);
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = {FailingTool.class})
    interface ServiceWithRecommendedHandlers {
        String chat(String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            tools = {FailingTool.class},
            toolExecutionErrorHandlerName = "execHandler")
    interface ServiceWithNamedExecutionHandler {
        String chat(String question);
    }

    @Test
    void aiService_failsInvocationWhenToolThrows_withRecommendedHandler() {
        Instance<Object> lookup = lookupWithToolCallingModel();

        ServiceWithRecommendedHandlers service =
                CommonAIServiceCreator.create(lookup, ServiceWithRecommendedHandlers.class);

        RuntimeException failure = assertThrows(RuntimeException.class, () -> service.chat("Where is my order?"));
        assertTrue(hasMessageInChain(failure, TOOL_FAILURE));
    }

    @Test
    void aiService_sendsNamedHandlerResultToLlm_whenToolThrows() {
        Instance<Object> lookup = lookupWithToolCallingModel();
        ToolExecutionErrorHandler executionHandler =
                (error, context) -> ToolErrorHandlerResult.text("handled: " + error.getMessage());
        stubNamedBean(lookup, ToolExecutionErrorHandler.class, "execHandler", executionHandler);

        ServiceWithNamedExecutionHandler service =
                CommonAIServiceCreator.create(lookup, ServiceWithNamedExecutionHandler.class);

        assertEquals("handled: " + TOOL_FAILURE, service.chat("Where is my order?"));
    }

    /** Chat model that calls the only tool it is offered, then answers with the tool result. */
    private static ChatResponse toolCallingModel(ChatRequest request) {
        List<ChatMessage> messages = request.messages();
        if (messages.get(messages.size() - 1) instanceof ToolExecutionResultMessage toolResult) {
            return response(AiMessage.from(toolResult.text()));
        }
        return response(AiMessage.from(ToolExecutionRequest.builder()
                .id("call-1")
                .name(request.toolSpecifications().get(0).name())
                .arguments("{}")
                .build()));
    }

    private static ChatResponse response(AiMessage aiMessage) {
        return ChatResponse.builder().aiMessage(aiMessage).build();
    }

    @SuppressWarnings("unchecked")
    private static Instance<Object> lookupWithToolCallingModel() {
        Instance<Object> lookup = mock(Instance.class);
        Instance<ChatModel> chatModelInstance = mock(Instance.class);
        ChatModel chatModel = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest chatRequest) {
                return toolCallingModel(chatRequest);
            }
        };
        when(lookup.select(ChatModel.class)).thenReturn(chatModelInstance);
        when(chatModelInstance.isResolvable()).thenReturn(true);
        when(chatModelInstance.get()).thenReturn(chatModel);
        Instance<FailingTool> toolInstance = mock(Instance.class);
        when(lookup.select(FailingTool.class)).thenReturn(toolInstance);
        when(toolInstance.isResolvable()).thenReturn(false);
        return lookup;
    }

    @SuppressWarnings("unchecked")
    private static <H> void stubNamedBean(Instance<Object> lookup, Class<H> type, String name, H bean) {
        Instance<H> instance = mock(Instance.class);
        when(lookup.select(type, NamedLiteral.of(name))).thenReturn(instance);
        when(instance.isResolvable()).thenReturn(true);
        when(instance.get()).thenReturn(bean);
    }

    private long countLogs(Level level) {
        return records.stream().filter(record -> record.getLevel() == level).count();
    }

    private static boolean hasMessageInChain(Throwable failure, String message) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (message.equals(cause.getMessage())) {
                return true;
            }
        }
        return false;
    }
}
