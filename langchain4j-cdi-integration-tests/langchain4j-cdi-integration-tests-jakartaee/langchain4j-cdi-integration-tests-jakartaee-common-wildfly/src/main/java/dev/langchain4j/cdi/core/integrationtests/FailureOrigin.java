package dev.langchain4j.cdi.core.integrationtests;

import jakarta.validation.ConstraintViolationException;
import java.util.stream.Stream;

/**
 * Says where a failure of a workflow comes from. The workflow engine validates the arguments of a phase before it calls
 * it, and a server that validates the methods of its beans does it inside that call: only the stack tells them apart.
 */
final class FailureOrigin {

    /** The class of the engine that validates the arguments of a phase. */
    private static final String ENGINE_VALIDATION = "dev.langchain4j.cdi.agenticai.workflow.ParameterValidation";

    private FailureOrigin() {}

    /**
     * @param failure the violation
     * @return whether the workflow engine found it: it is then created by the validation of the engine
     */
    static boolean refusedByTheEngine(ConstraintViolationException failure) {
        StackTraceElement[] frames = failure.getStackTrace();
        return frames.length > 0 && frames[0].getClassName().equals(ENGINE_VALIDATION);
    }

    /**
     * @param failure what a workflow failed with
     * @return the class it was thrown in, and whether the validation of the engine was running
     */
    static String of(Throwable failure) {
        StackTraceElement[] frames = failure.getStackTrace();
        if (frames.length == 0) {
            return "nowhere";
        }
        boolean engine =
                Stream.of(frames).anyMatch(frame -> frame.getClassName().equals(ENGINE_VALIDATION));
        return frames[0].getClassName() + (engine ? " in" : " outside") + " the validation of the engine";
    }
}
