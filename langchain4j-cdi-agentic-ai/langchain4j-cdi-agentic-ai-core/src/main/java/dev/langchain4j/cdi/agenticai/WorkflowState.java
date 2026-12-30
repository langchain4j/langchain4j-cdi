package dev.langchain4j.cdi.agenticai;

import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Optional;

/**
 * What one workflow run has produced so far: the event that triggered it and the values its phases returned. Workflow
 * methods receive these values as parameters, by type.
 *
 * <p>It stays readable after the run has ended.
 */
public interface WorkflowState {

    /** @return the event that triggered the workflow */
    Object event();

    /**
     * The values the phases returned, oldest first. A {@code jakarta.ai.agent.Result} is followed by its
     * {@code details} when they are not {@code null}; {@code void} phases and {@code null} values add nothing.
     *
     * @return the values, never {@code null}
     */
    List<Object> results();

    /** How far a workflow went. */
    enum Status {
        /** The workflow is in progress. */
        RUNNING,
        /** Every decision and action has run, and the outcome, if the agent has one, has returned. */
        COMPLETED,
        /** A decision stopped the workflow: what it returned, when it is not a boolean, is the last result. */
        STOPPED,
        /** The workflow did not start: its trigger only applies to an agent that exists already, and none did. */
        SKIPPED,
        /** The workflow ended with an exception, see {@link WorkflowFailedException}. */
        FAILED
    }

    /** @return how far the workflow went */
    Status status();

    /**
     * Tells a workflow that ran to its end from one that a decision stopped, that did not start or that failed.
     *
     * @return whether the {@linkplain #status() status} is {@link Status#COMPLETED}
     */
    default boolean completed() {
        return status() == Status.COMPLETED;
    }

    /**
     * Looks up a value by type, the way a parameter of a workflow method is resolved: the triggering event when it is
     * of that type, else the most recently returned value of that type.
     *
     * @param type the type to look for; a primitive type stands for its wrapper class
     * @param <T> the type to look for
     * @return the value, or empty when the workflow holds none of that type
     */
    <T> Optional<T> find(Class<T> type);

    /**
     * The value of a type most recently returned by a phase. Unlike {@link #find(Class)} it never returns the
     * triggering event: it is what to read to get what the workflow produced.
     *
     * @param type the type to look for; a primitive type stands for its wrapper class
     * @param <T> the type to look for
     * @return the value, or empty when no phase returned a value of that type
     */
    default <T> Optional<T> lastResult(Class<T> type) {
        // A value is never of a primitive type: int.class finds what a phase that returns int returned
        @SuppressWarnings("unchecked")
        Class<T> boxed = (Class<T>) MethodType.methodType(type).wrap().returnType();
        List<Object> results = results();
        for (int i = results.size() - 1; i >= 0; i--) {
            if (boxed.isInstance(results.get(i))) {
                return Optional.of(boxed.cast(results.get(i)));
            }
        }
        return Optional.empty();
    }

    /**
     * The last of the {@link #results()}: the value the most recent non-void phase returned, or, when that value is a
     * {@code jakarta.ai.agent.Result} with details, its details.
     *
     * <p>The values are data: one that is a bean of the workflow scope is not usable once the workflow has ended.
     *
     * @return the last result, or empty when no phase returned a value
     */
    default Optional<Object> lastResult() {
        List<Object> results = results();
        return results.isEmpty() ? Optional.empty() : Optional.of(results.get(results.size() - 1));
    }
}
