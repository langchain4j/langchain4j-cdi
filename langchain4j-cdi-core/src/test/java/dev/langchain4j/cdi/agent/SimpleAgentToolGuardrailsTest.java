package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.Echo;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.EchoingChatModel;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.ReplacingOutputGuardrail;
import dev.langchain4j.cdi.aiservice.ToolGuardrailFixtures.RewritingInputGuardrail;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import dev.langchain4j.guardrail.config.ToolInputGuardrailsConfig;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests the tool guardrail attributes of {@code @RegisterSimpleAgent}, with and without an {@code @Agent} method. */
class SimpleAgentToolGuardrailsTest {

    interface Echoer {

        String echo(String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"echo"},
            toolInputGuardrailNames = {"rewriting"},
            toolOutputGuardrailNames = {"replacing"})
    public interface NamedGuardrailsAgent extends Echoer {

        @Agent
        @UserMessage("Echo {{topic}}")
        String echo(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"echo"},
            toolInputGuardrailNames = {"rewriting"},
            toolOutputGuardrailNames = {"replacing"})
    public interface NamedGuardrailsAiService extends Echoer {

        @UserMessage("Echo {{topic}}")
        String echo(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"echo"},
            toolInputGuardrails = RewritingInputGuardrail.class,
            toolOutputGuardrails = ReplacingOutputGuardrail.class,
            toolInputGuardrailsConfigName = "noRewriteNote")
    public interface ClassGuardrailsAgent extends Echoer {

        @Agent
        @UserMessage("Echo {{topic}}")
        String echo(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"echo"},
            toolInputGuardrails = RewritingInputGuardrail.class,
            toolOutputGuardrails = ReplacingOutputGuardrail.class,
            toolInputGuardrailsConfigName = "noRewriteNote")
    public interface ClassGuardrailsAiService extends Echoer {

        @UserMessage("Echo {{topic}}")
        String echo(@V("topic") String topic);
    }

    @Test
    void agentMethod_appliesTheNamedToolGuardrails() {
        assertAppliesTheNamedToolGuardrails(NamedGuardrailsAgent.class);
    }

    @Test
    void aiService_appliesTheNamedToolGuardrails() {
        assertAppliesTheNamedToolGuardrails(NamedGuardrailsAiService.class);
    }

    @Test
    void agentMethod_appliesTheToolGuardrailClassesAndTheirConfig() {
        assertAppliesTheToolGuardrailClassesAndTheirConfig(ClassGuardrailsAgent.class);
    }

    @Test
    void aiService_appliesTheToolGuardrailClassesAndTheirConfig() {
        assertAppliesTheToolGuardrailClassesAndTheirConfig(ClassGuardrailsAiService.class);
    }

    private static void assertAppliesTheNamedToolGuardrails(Class<? extends Echoer> agentClass) {
        Instance<Object> lookup = lookup();
        Echo echo = new Echo();
        bind(lookup, "echo", echo);
        bind(lookup, "rewriting", ToolInputGuardrail.class, new RewritingInputGuardrail());
        bind(lookup, "replacing", ToolOutputGuardrail.class, new ReplacingOutputGuardrail());
        bindDefaultChatModel(lookup);

        String answer = CommonAgentCreator.create(lookup, agentClass).echo("cdi");

        assertEquals(List.of("rewritten"), echo.texts);
        assertTrue(answer.contains("guarded:echo:rewritten"), answer);
    }

    private static void assertAppliesTheToolGuardrailClassesAndTheirConfig(Class<? extends Echoer> agentClass) {
        Instance<Object> lookup = lookup();
        Echo echo = new Echo();
        bind(lookup, "echo", echo);
        bind(
                lookup,
                "noRewriteNote",
                ToolInputGuardrailsConfig.class,
                ToolInputGuardrailsConfig.builder()
                        .argumentsRewriteNoteEnabled(false)
                        .build());
        bindDefaultChatModel(lookup);

        String answer = CommonAgentCreator.create(lookup, agentClass).echo("cdi");

        assertEquals(List.of("rewritten"), echo.texts);
        // the configuration turns off the note telling the LLM that its arguments were rewritten
        assertEquals("guarded:echo:rewritten", answer);
    }

    @SuppressWarnings("unchecked")
    private static void bindDefaultChatModel(Instance<Object> lookup) {
        Instance<ChatModel> chatModel = mock(Instance.class);
        when(chatModel.isResolvable()).thenReturn(true);
        when(chatModel.get()).thenReturn(new EchoingChatModel());
        doReturn(chatModel).when(lookup).select(ChatModel.class);
    }
}
