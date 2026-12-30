package dev.langchain4j.cdi.agenticai.buildcompatible;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import jakarta.enterprise.event.ObserverException;
import java.io.IOException;
import org.junit.jupiter.api.Test;

/** What the observer of a trigger throws for a failed workflow, with and without a container that wraps it. */
class AgentTriggerObserverTest {

    private static WorkflowFailedException failed(Throwable failure) {
        return new WorkflowFailedException("agent", null, failure);
    }

    @Test
    void aContainerThatDoesNotWrapGetsAnObserverExceptionAroundTheFailure() {
        IllegalStateException failure = new IllegalStateException("boom");

        Exception thrown = AgentTriggerObserver.failure(failed(failure), false);

        assertThat(thrown).isInstanceOf(ObserverException.class).hasCause(failure);
    }

    @Test
    void aContainerThatWrapsGetsTheFailureItself() {
        IllegalStateException unchecked = new IllegalStateException("boom");
        IOException checked = new IOException("disk");

        assertThat(AgentTriggerObserver.failure(failed(unchecked), true)).isSameAs(unchecked);
        assertThat(AgentTriggerObserver.failure(failed(checked), true)).isSameAs(checked);
    }

    @Test
    void anObserverExceptionOfANestedWorkflowIsNotWrappedTwice() {
        IOException nested = new IOException("disk");

        // The container wraps it again: the code that fired the outer event sees one ObserverException
        assertThat(AgentTriggerObserver.failure(failed(new ObserverException(nested)), true))
                .isSameAs(nested);
        ObserverException withoutCause = new ObserverException("alone");
        assertThat(AgentTriggerObserver.failure(failed(withoutCause), true)).isSameAs(withoutCause);
    }

    @Test
    void anErrorIsThrownAsItIs() {
        StackOverflowError error = new StackOverflowError();

        assertThatThrownBy(() -> AgentTriggerObserver.failure(failed(error), true))
                .isSameAs(error);
        assertThatThrownBy(() -> AgentTriggerObserver.failure(failed(error), false))
                .isSameAs(error);
    }

    @Test
    void aThrowableThatIsNeitherAnExceptionNorAnErrorIsCarriedByTheWorkflowFailure() {
        Throwable odd = new Throwable("odd");
        WorkflowFailedException failed = failed(odd);

        assertThat(AgentTriggerObserver.failure(failed, true)).isSameAs(failed);
    }
}
