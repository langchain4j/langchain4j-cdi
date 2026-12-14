package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.service.guardrail.ToolOutputGuardrails;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

/** Tool of the tool guardrail tests, declaring its own output guardrail. */
@ApplicationScoped
@Named("echoTool")
public class EchoTool {

    /** Creates a new instance. */
    public EchoTool() {}

    /**
     * Echoes a text.
     *
     * @param text the text
     * @return the text, prefixed
     */
    @Tool("Echoes a text")
    @ToolOutputGuardrails(CheckingToolOutputGuardrail.class)
    public String echo(String text) {
        return "echo:" + text;
    }
}
