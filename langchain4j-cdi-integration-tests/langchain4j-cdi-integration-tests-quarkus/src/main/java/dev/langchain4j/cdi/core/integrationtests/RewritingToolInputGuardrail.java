package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrailRequest;
import dev.langchain4j.guardrail.ToolInputGuardrailResult;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.util.Map;

/** Tool input guardrail, named by {@code toolInputGuardrailNames}, replacing the argument of the tool call. */
@ApplicationScoped
@Named("rewritingToolInput")
public class RewritingToolInputGuardrail implements ToolInputGuardrail {

    @Inject
    ToolGuardrailMarks marks;

    /** Creates a new instance. */
    public RewritingToolInputGuardrail() {}

    @Override
    public ToolInputGuardrailResult validate(ToolInputGuardrailRequest request) {
        String argument = request.toolArgumentsAsMap().keySet().iterator().next();
        return successWithArguments(Map.of(argument, marks.rewrittenText()));
    }
}
