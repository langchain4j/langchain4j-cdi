package dev.langchain4j.cdi.telemetry;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.langchain4j.agentic.observability.PlannerModelResponse;
import dev.langchain4j.agentic.planner.AgentInstance;
import dev.langchain4j.agentic.planner.AgenticSystemTopology;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.decision.response.DecisionResponse;
import dev.langchain4j.model.decision.response.YesNoAnswer;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.model.output.TokenUsage;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanBuilder;
import io.opentelemetry.api.trace.Tracer;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests the spans that {@link SpanAgentListener} creates for the models called by the planners of agentic patterns. */
class SpanAgentListenerTest {

    private final Tracer tracer = mock(Tracer.class);
    private final SpanBuilder spanBuilder = mock(SpanBuilder.class, RETURNS_SELF);
    private final Span span = mock(Span.class, RETURNS_SELF);
    private final AgenticScope agenticScope = mock(AgenticScope.class);
    private final AgentInstance agent = mock(AgentInstance.class);
    private final SpanAgentListener listener = new SpanAgentListener();

    @BeforeEach
    void setUp() throws ReflectiveOperationException {
        when(tracer.spanBuilder("plan supervisor")).thenReturn(spanBuilder);
        when(spanBuilder.startSpan()).thenReturn(span);
        when(agent.name()).thenReturn("supervisor");
        when(agent.agentId()).thenReturn("supervisor-1");
        when(agent.description()).thenReturn("routes the requests");
        when(agent.topology()).thenReturn(AgenticSystemTopology.STAR);
        when(agenticScope.memoryId()).thenReturn("conversation-1");
        Field tracerField = SpanAgentListener.class.getDeclaredField("tracer");
        tracerField.setAccessible(true);
        tracerField.set(listener, tracer);
    }

    @Test
    void plannerChatResponse_isTracedInPlanSpan() {
        ChatResponse chatResponse = ChatResponse.builder()
                .aiMessage(AiMessage.from("invoke the booking agent"))
                .id("response-1")
                .modelName("planner-model")
                .finishReason(FinishReason.STOP)
                .tokenUsage(new TokenUsage(10, 5))
                .build();

        listener.onPlannerModelResponse(new PlannerModelResponse(agenticScope, agent, chatResponse));

        verify(spanBuilder).setAttribute("gen_ai.operation.name", "plan");
        verify(spanBuilder).setAttribute("gen_ai.agent.name", "supervisor");
        verify(spanBuilder).setAttribute("gen_ai.agent.id", "supervisor-1");
        verify(spanBuilder).setAttribute("gen_ai.conversation.id", "conversation-1");
        verify(span).setAttribute("gen_ai.response.id", "response-1");
        verify(span).setAttribute("gen_ai.response.model", "planner-model");
        verify(span).setAttribute(AttributeKey.stringArrayKey("gen_ai.response.finish_reasons"), List.of("STOP"));
        verify(span).setAttribute("gen_ai.usage.input_tokens", 10L);
        verify(span).setAttribute("gen_ai.usage.output_tokens", 5L);
        verify(span).end();
    }

    @Test
    void plannerDecisionResponse_isTracedInPlanSpan() {
        DecisionResponse decisionResponse = DecisionResponse.builder()
                .answer("done", mock(YesNoAnswer.class))
                .modelName("decision-model")
                .tokenUsage(new TokenUsage(7, 1))
                .build();

        listener.onPlannerModelResponse(new PlannerModelResponse(agenticScope, agent, decisionResponse));

        verify(spanBuilder).setAttribute("gen_ai.operation.name", "plan");
        verify(span).setAttribute("gen_ai.response.model", "decision-model");
        verify(span).setAttribute("gen_ai.usage.input_tokens", 7L);
        verify(span).setAttribute("gen_ai.usage.output_tokens", 1L);
        verify(span).end();
    }

    @Test
    void plannerResponseWithoutModelNameAndTokenUsage_isTracedWithoutThem() {
        listener.onPlannerModelResponse(new PlannerModelResponse(agenticScope, agent, null, null));

        verify(spanBuilder).setAttribute("gen_ai.operation.name", "plan");
        verify(span, never()).setAttribute(eq("gen_ai.response.model"), (String) any());
        verify(span, never()).setAttribute(eq("gen_ai.usage.input_tokens"), anyLong());
        verify(span).end();
    }
}
