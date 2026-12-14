package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.guardrail.config.ToolInputGuardrailsConfig;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Named;

/**
 * Bean injected into the tool guardrails, which proves that they are CDI beans, and producer of their configuration.
 */
@ApplicationScoped
public class ToolGuardrailMarks {

    /** Creates a new instance. */
    public ToolGuardrailMarks() {}

    /**
     * The text that the input guardrail gives to the tool in place of the one of the LLM.
     *
     * @return the rewritten text
     */
    public String rewrittenText() {
        return "rewritten";
    }

    /**
     * The suffix that the output guardrail adds to the result of the tool.
     *
     * @return the suffix
     */
    public String checkedSuffix() {
        return ":checked";
    }

    /**
     * A configuration without the note telling the LLM that a guardrail rewrote the arguments of its call.
     *
     * @return the configuration of the tool input guardrails
     */
    @Produces
    @ApplicationScoped
    @Named("noRewriteNote")
    public ToolInputGuardrailsConfig noRewriteNote() {
        return ToolInputGuardrailsConfig.builder()
                .argumentsRewriteNoteEnabled(false)
                .build();
    }
}
