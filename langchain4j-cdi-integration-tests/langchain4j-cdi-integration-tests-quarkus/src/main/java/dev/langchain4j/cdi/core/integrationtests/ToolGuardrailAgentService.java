package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/** Agent whose tool calls go through a named tool input guardrail and the output guardrail of the tool. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSimpleAgent(
        chatModelName = "tool-guardrail-model",
        toolNames = {"echoTool"},
        toolInputGuardrailNames = {"rewritingToolInput"},
        toolInputGuardrailsConfigName = "noRewriteNote")
public interface ToolGuardrailAgentService {

    /**
     * Sends a message to the model, which calls the echo tool.
     *
     * @param message the message
     * @return the tool result that the model got
     */
    @Agent(description = "Echoes a message")
    @UserMessage("{{message}}")
    String chat(@V("message") String message);
}
