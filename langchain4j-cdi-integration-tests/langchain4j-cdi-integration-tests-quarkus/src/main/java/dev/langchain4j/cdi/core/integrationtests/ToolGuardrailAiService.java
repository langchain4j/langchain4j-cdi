package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterAIService;

/** AI service whose tool calls go through a named tool input guardrail and the output guardrail of the tool. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterAIService(
        chatModelName = "tool-guardrail-model",
        tools = EchoTool.class,
        toolInputGuardrailNames = {"rewritingToolInput"},
        toolInputGuardrailsConfigName = "noRewriteNote")
public interface ToolGuardrailAiService {

    /**
     * Sends a message to the model, which calls the echo tool.
     *
     * @param message the message
     * @return the tool result that the model got
     */
    String chat(String message);
}
