package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.guardrail.ToolOutputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrailRequest;
import dev.langchain4j.guardrail.ToolOutputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

/**
 * Tool output guardrail declared with {@code @ToolOutputGuardrails} on {@link EchoTool}: LangChain4j creates it from
 * its class, through the CDI class instance factory. It is named so that ArC does not remove it as unused.
 */
@ApplicationScoped
@Named("checkingToolOutput")
public class CheckingToolOutputGuardrail implements ToolOutputGuardrail {

    @Inject
    ToolGuardrailMarks marks;

    /** Creates a new instance. */
    public CheckingToolOutputGuardrail() {}

    @Override
    public ToolOutputGuardrailResult validate(ToolOutputGuardrailRequest request) {
        return successWith(request.text() + marks.checkedSuffix());
    }
}
