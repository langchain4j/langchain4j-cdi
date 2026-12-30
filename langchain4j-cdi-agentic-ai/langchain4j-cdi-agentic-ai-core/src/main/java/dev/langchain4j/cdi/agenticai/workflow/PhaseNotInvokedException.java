package dev.langchain4j.cdi.agenticai.workflow;

/**
 * Tells that a workflow method could not be invoked at all: an argument could not be found for one of its parameters,
 * or the method is not accessible. The cause is what went wrong.
 *
 * <p>Such a failure is a mistake in the application, not a failure of the phase: the exception handlers of the agent
 * are not given a chance to hide it.
 */
final class PhaseNotInvokedException extends Exception {

    private static final long serialVersionUID = 1L;

    PhaseNotInvokedException(Throwable cause) {
        super(cause.getMessage(), cause, false, false);
    }
}
