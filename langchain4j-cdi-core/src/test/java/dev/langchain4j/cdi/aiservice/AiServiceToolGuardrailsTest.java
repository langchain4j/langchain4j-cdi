package dev.langchain4j.cdi.aiservice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.Echo;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.EchoingChatModel;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.ReplacingOutputGuardrail;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.RewritingInputGuardrail;
import dev.langchain4j.cdi.spi.RegisterAIService;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import dev.langchain4j.guardrail.config.ToolInputGuardrailsConfig;
import dev.langchain4j.model.chat.ChatModel;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Tests the tool guardrail attributes of {@code @RegisterAIService}. */
class AiServiceToolGuardrailsTest {

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(tools = Echo.class)
    interface UnguardedService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            tools = Echo.class,
            toolInputGuardrailNames = {"rewriting"},
            toolOutputGuardrailNames = {"replacing"})
    interface NamedGuardrailsService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            tools = Echo.class,
            toolInputGuardrails = RewritingInputGuardrail.class,
            toolOutputGuardrails = ReplacingOutputGuardrail.class)
    interface ClassGuardrailsService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            tools = Echo.class,
            toolInputGuardrails = RewritingInputGuardrail.class,
            toolInputGuardrailsConfigName = "noRewriteNote")
    interface ConfiguredGuardrailsService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            tools = Echo.class,
            toolInputGuardrails = RewritingInputGuardrail.class,
            toolInputGuardrailNames = {"missing"})
    interface ClassesAndNamesService {

        String chat(String message);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterAIService(
            tools = Echo.class,
            toolInputGuardrailNames = {"missing"})
    interface MissingGuardrailService {

        String chat(String message);
    }

    @Test
    void withoutToolGuardrails_theToolGetsTheArgumentsOfTheLlm() {
        Echo echo = new Echo();

        String answer = CommonAIServiceCreator.create(lookup(echo), UnguardedService.class)
                .chat("hello");

        assertEquals(List.of("original"), echo.texts);
        assertEquals("echo:original", answer);
    }

    @Test
    void namedToolGuardrails_rewriteTheArgumentsAndReplaceTheResult() {
        Echo echo = new Echo();
        Instance<Object> lookup = lookup(echo);
        bind(lookup, "rewriting", ToolInputGuardrail.class, new RewritingInputGuardrail());
        bind(lookup, "replacing", ToolOutputGuardrail.class, new ReplacingOutputGuardrail());

        String answer = CommonAIServiceCreator.create(lookup, NamedGuardrailsService.class)
                .chat("hello");

        assertEquals(List.of("rewritten"), echo.texts);
        assertTrue(answer.contains("guarded:echo:rewritten"), answer);
    }

    @Test
    void toolGuardrailClasses_areInstantiatedWhenTheyAreNotBeans() {
        Echo echo = new Echo();

        String answer = CommonAIServiceCreator.create(lookup(echo), ClassGuardrailsService.class)
                .chat("hello");

        assertEquals(List.of("rewritten"), echo.texts);
        assertTrue(answer.contains("guarded:echo:rewritten"), answer);
        // by default the tool result also carries a note telling the LLM that its arguments were rewritten
        assertNotEquals("guarded:echo:rewritten", answer);
    }

    @Test
    void toolInputGuardrailsConfig_isApplied() {
        Echo echo = new Echo();
        Instance<Object> lookup = lookup(echo);
        bind(
                lookup,
                "noRewriteNote",
                ToolInputGuardrailsConfig.class,
                ToolInputGuardrailsConfig.builder()
                        .argumentsRewriteNoteEnabled(false)
                        .build());

        String answer = CommonAIServiceCreator.create(lookup, ConfiguredGuardrailsService.class)
                .chat("hello");

        // the configuration turns the arguments rewrite note off
        assertEquals("echo:rewritten", answer);
    }

    @Test
    void toolGuardrailClassesAndNames_useTheClassesAndLogAWarning() {
        Echo echo = new Echo();

        List<LogRecord> records = captureLogs(
                AiServiceSettings.class,
                () -> CommonAIServiceCreator.create(lookup(echo), ClassesAndNamesService.class)
                        .chat("hello"));

        assertEquals(List.of("rewritten"), echo.texts);
        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING
                        && List.of(r.getParameters()).contains("toolInputGuardrail")));
    }

    @Test
    void unresolvableToolGuardrailName_isSkippedWithAWarning() {
        Echo echo = new Echo();

        List<LogRecord> records = captureLogs(
                CdiLookupHelper.class,
                () -> CommonAIServiceCreator.create(lookup(echo), MissingGuardrailService.class)
                        .chat("hello"));

        assertEquals(List.of("original"), echo.texts);
        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING
                        && List.of(r.getParameters()).contains("missing")));
    }

    /** A lookup where only the echo tool and the default chat model are resolvable. */
    @SuppressWarnings("unchecked")
    private static Instance<Object> lookup(Echo echo) {
        Instance<Object> unresolvable = mock(Instance.class);
        Instance<Object> lookup = mock(
                Instance.class,
                invocation -> invocation.getMethod().getName().equals("select")
                        ? unresolvable
                        : RETURNS_DEFAULTS.answer(invocation));
        doReturn(resolvable(new EchoingChatModel())).when(lookup).select(ChatModel.class);
        doReturn(resolvable(echo)).when(lookup).select(Echo.class);
        return lookup;
    }

    private static <T> void bind(Instance<Object> lookup, String name, Class<T> type, T bean) {
        doReturn(resolvable(bean)).when(lookup).select(type, NamedLiteral.of(name));
    }

    @SuppressWarnings("unchecked")
    private static <T> Instance<T> resolvable(T bean) {
        Instance<T> instance = mock(Instance.class);
        when(instance.isResolvable()).thenReturn(true);
        when(instance.get()).thenReturn(bean);
        return instance;
    }

    private static List<LogRecord> captureLogs(Class<?> loggingClass, Runnable action) {
        Logger logger = Logger.getLogger(loggingClass.getName());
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
            action.run();
        } finally {
            logger.removeHandler(handler);
        }
        return records;
    }
}
