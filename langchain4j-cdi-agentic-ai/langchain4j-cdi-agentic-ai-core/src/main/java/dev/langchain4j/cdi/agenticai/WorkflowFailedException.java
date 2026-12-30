package dev.langchain4j.cdi.agenticai;

import java.util.Objects;
import java.util.Optional;

/**
 * Thrown by an {@link AgentRunner} when a workflow ends with an exception: a phase threw one that no exception handler
 * of the agent recovered from, or a phase could not be invoked. The cause is that exception, the very instance the
 * phase threw.
 *
 * <p>An observer that starts a workflow for a CDI event reports this failure to the code that fired the event as an
 * {@code ObserverException} whose cause is the {@linkplain #failure() exception the phase threw}.
 */
public final class WorkflowFailedException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String agentName;
    private final transient WorkflowState state;

    /**
     * @param agentName the name of the agent whose workflow failed
     * @param state what the workflow had produced, may be {@code null}
     * @param cause the exception the phase threw
     */
    public WorkflowFailedException(String agentName, WorkflowState state, Throwable cause) {
        super("The workflow of agent " + agentName + " failed: " + cause, Objects.requireNonNull(cause, "cause"));
        this.agentName = agentName;
        this.state = state;
    }

    /** @return the name of the agent whose workflow failed */
    public String agentName() {
        return agentName;
    }

    /**
     * What the workflow had produced when it failed.
     *
     * @return the state, of status {@link WorkflowState.Status#FAILED}; empty once this exception has been serialized
     */
    public Optional<WorkflowState> state() {
        return Optional.ofNullable(state);
    }

    /**
     * The exception the phase threw, also when the failing phase was itself running another workflow through the
     * engine.
     *
     * @return the first cause that is not a {@code WorkflowFailedException}
     */
    public Throwable failure() {
        Throwable failure = getCause();
        while (failure instanceof WorkflowFailedException nested && nested.getCause() != null) {
            failure = nested.getCause();
        }
        return failure;
    }
}
