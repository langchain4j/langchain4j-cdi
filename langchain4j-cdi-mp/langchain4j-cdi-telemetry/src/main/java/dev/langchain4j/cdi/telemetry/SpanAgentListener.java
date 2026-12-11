/** */
package dev.langchain4j.cdi.telemetry;

import dev.langchain4j.agentic.observability.AgentInvocationError;
import dev.langchain4j.agentic.observability.AgentListener;
import dev.langchain4j.agentic.observability.AgentResponse;
import dev.langchain4j.agentic.observability.PlannerModelResponse;
import dev.langchain4j.agentic.planner.AgentInstance;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.cdi.telemetry.conventions.GenAIAttributes;
import dev.langchain4j.cdi.telemetry.conventions.GenAIOperations;
import dev.langchain4j.model.output.TokenUsage;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Scope;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Inject;

/**
 * Creates metrics that follow the <a
 * href="https://opentelemetry.io/docs/specs/semconv/gen-ai/gen-ai-agent-spans/">Semantic Conventions for GenAI agent
 * and framework spans</a>.
 *
 * @author Buhake Sindi
 * @since 20 June 2026
 */
@Dependent
public class SpanAgentListener extends GenAITracingTelemetry implements AgentListener {

    /** Creates a new instance. */
    public SpanAgentListener() {}

    @Inject
    private Tracer tracer;

    @Override
    public void afterAgentInvocation(AgentResponse agentResponse) {
        Span span = createAgentSpan(GenAIOperations.INVOKE_AGENT, agentResponse.agenticScope(), agentResponse.agent());
        try (Scope scope = span.makeCurrent()) {
            if (agentResponse.chatRequest() != null) traceChatRequest(span, agentResponse.chatRequest());
            if (agentResponse.chatResponse() != null) traceChatResponse(span, agentResponse.chatResponse());
        } finally {
            span.end();
        }
    }

    @Override
    public void onAgentInvocationError(AgentInvocationError agentInvocationError) {
        Span span = createAgentSpan(
                GenAIOperations.INVOKE_AGENT, agentInvocationError.agenticScope(), agentInvocationError.agent());
        try (Scope scope = span.makeCurrent()) {
            traceException(span, agentInvocationError.error());
        } finally {
            span.end();
        }
    }

    /**
     * Traces the response of a model that the planner of an agentic pattern called itself, like the one a supervisor
     * asks for the next agent to invoke, in a {@code plan} span. The models called by the sub-agents are traced by
     * their own invocations.
     *
     * <p>The span is created once the model has answered, so it has no meaningful duration. When the model also has a
     * {@link GenAISpanChatModelListener} or a {@link GenAISpanDecisionModelListener}, the same call is traced by that
     * listener too, as a {@code chat} or {@code decision} span.
     */
    @Override
    public void onPlannerModelResponse(PlannerModelResponse plannerModelResponse) {
        Span span = createAgentSpan(
                GenAIOperations.PLAN, plannerModelResponse.agenticScope(), plannerModelResponse.agent());
        try (Scope scope = span.makeCurrent()) {
            if (plannerModelResponse.chatResponse() != null) {
                traceChatResponse(span, plannerModelResponse.chatResponse());
            } else {
                // a decision model, or a planner that reports the token usage and the model name only
                if (plannerModelResponse.modelName() != null)
                    span.setAttribute(GenAIAttributes.RESPONSE_MODEL.toString(), plannerModelResponse.modelName());
                TokenUsage tokenUsage = plannerModelResponse.tokenUsage();
                if (tokenUsage != null) {
                    if (tokenUsage.outputTokenCount() != null)
                        span.setAttribute(
                                GenAIAttributes.USAGE_OUTPUT_TOKENS.toString(), tokenUsage.outputTokenCount());

                    if (tokenUsage.inputTokenCount() != null)
                        span.setAttribute(GenAIAttributes.USAGE_INPUT_TOKENS.toString(), tokenUsage.inputTokenCount());
                }
            }
        } finally {
            span.end();
        }
    }

    private Span createAgentSpan(
            final GenAIOperations operation, final AgenticScope agenticScope, final AgentInstance agent) {
        SpanBuilder spanBuilder = tracer.spanBuilder(operation.toString() + " " + agent.name())
                .setSpanKind(SpanKind.CLIENT)
                .setAttribute(GenAIAttributes.OPERATION_NAME.toString(), operation.toString())
                .setAttribute(GenAIAttributes.AGENT_DESCRIPTION.toString(), agent.description())
                .setAttribute(GenAIAttributes.AGENT_ID.toString(), agent.agentId())
                .setAttribute(GenAIAttributes.AGENT_NAME.toString(), agent.name())
                .setAttribute("agent.topology", agent.topology().name());

        if (agenticScope.memoryId() != null) {
            spanBuilder.setAttribute(
                    GenAIAttributes.CONVERSATION_ID.toString(), String.valueOf(agenticScope.memoryId()));
        }

        return spanBuilder.startSpan();
    }
}
