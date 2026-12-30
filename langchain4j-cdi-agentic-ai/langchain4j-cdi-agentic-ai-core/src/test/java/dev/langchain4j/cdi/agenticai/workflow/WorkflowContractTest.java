package dev.langchain4j.cdi.agenticai.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import jakarta.ai.agent.Result;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.ObserverException;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** What holds for the workflow types whatever their implementation: the behaviour outside a workflow. */
class WorkflowContractTest {

    private record FixedState(Object event, List<Object> results) implements WorkflowState {
        @Override
        public <T> Optional<T> find(Class<T> type) {
            return Optional.empty();
        }

        @Override
        public Status status() {
            return Status.COMPLETED;
        }
    }

    @Test
    void theLastResultOfATypeIsNeverTheEvent() {
        WorkflowState state = new FixedState("event", List.of("first", 2, "second", 3L));

        assertThat(state.lastResult(String.class)).contains("second");
        assertThat(state.lastResult(Integer.class)).contains(2);
        assertThat(state.lastResult(Number.class)).contains(3L);
        assertThat(new FixedState("event", List.of(2)).lastResult(String.class)).isEmpty();
    }

    @Test
    void aValueIsFoundByItsPrimitiveTypeToo() {
        DefaultWorkflowState state = new DefaultWorkflowState("event", String.class);
        state.add(42, int.class);
        state.add(true, Boolean.class);

        assertThat(state.find(int.class)).contains(42);
        assertThat(state.find(Integer.class)).contains(42);
        assertThat(state.find(boolean.class)).contains(true);
        assertThat(state.find(long.class)).isEmpty();
        assertThat(state.lastResult(int.class)).contains(42);
        assertThat(state.lastResult(boolean.class)).contains(true);
        assertThat(state.lastResult(double.class)).isEmpty();
    }

    @Test
    void aWorkflowIsCompletedOnlyWithThatStatus() {
        assertThat(new FixedState("event", List.of()).completed()).isTrue();
        assertThat(DefaultWorkflowState.skipped("event").completed()).isFalse();
        assertThat(DefaultWorkflowState.skipped("event").status()).isEqualTo(WorkflowState.Status.SKIPPED);
    }

    @Test
    void aFailedWorkflowIsReportedToTheCodeThatFiredTheEventAsAnObserverException() {
        IllegalStateException thrown = new IllegalStateException("boom");
        WorkflowFailedException failed = new WorkflowFailedException("agent", null, thrown);
        WorkflowFailedException outer = new WorkflowFailedException("outer", null, failed);
        ObserverException fromAnotherWorkflow = new ObserverException(thrown);

        assertThat(failed.agentName()).isEqualTo("agent");
        assertThat(failed.state()).isEmpty();
        assertThat(WorkflowEngine.observerException(failed).getCause()).isSameAs(thrown);
        // A phase that ran another workflow through the engine: one exception, caused by what the phase threw
        assertThat(outer.failure()).isSameAs(thrown);
        assertThat(WorkflowEngine.observerException(outer).getCause()).isSameAs(thrown);
        // A phase that fired the event of another workflow: the exception of that event, as it is
        assertThat(WorkflowEngine.observerException(new WorkflowFailedException("agent", null, fromAnotherWorkflow)))
                .isSameAs(fromAnotherWorkflow);
    }

    @Test
    void noWorkflowRunsOnAThreadThatStartedNone() {
        assertThat(WorkflowContext.currentRun()).isEmpty();
    }

    @Test
    void theContextIsThatOfWorkflowScopedAndIsInactiveOutsideAWorkflow() {
        WorkflowContext context = new WorkflowContext();

        assertThat(context.getScope()).isEqualTo(WorkflowScoped.class);
        assertThat(context.isActive()).isFalse();
    }

    @Test
    void theFacadeSeesNoConversationOutsideAWorkflow() {
        WorkflowConversationSource source = new WorkflowConversationSource();

        assertThat(source.runId()).isEmpty();
        assertThat(source.chatMemory(() -> {
                    throw new AssertionError("No memory is created outside a workflow");
                }))
                .isEmpty();
        assertThat(source.agentClass()).isEmpty();
    }

    @Test
    void theLastResultIsTheMostRecentlyReturnedValue() {
        assertThat(new FixedState("event", List.of()).lastResult()).isEmpty();
        assertThat(new FixedState("event", List.of("first", 2)).lastResult()).contains(2);
    }

    @Test
    void theLastResultOfAResultWithDetailsIsItsDetails() {
        Result result = new Result(true, "details");

        assertThat(new FixedState("event", List.of(result, "details")).lastResult())
                .contains("details");
        assertThat(new FixedState("event", List.of(new Result(false, null))).lastResult())
                .containsInstanceOf(Result.class);
    }
}
