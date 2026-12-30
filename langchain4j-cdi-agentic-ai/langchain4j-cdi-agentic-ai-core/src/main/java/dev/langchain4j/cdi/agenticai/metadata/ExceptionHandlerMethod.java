package dev.langchain4j.cdi.agenticai.metadata;

import java.lang.reflect.Method;
import java.util.Objects;

/**
 * A {@code @OnException} method of an agent.
 *
 * @param method the handler method
 * @param exceptionType the type of its first parameter: the handler applies to exceptions of this type, and the most
 *     specific handler wins
 */
public record ExceptionHandlerMethod(Method method, Class<? extends Throwable> exceptionType) {

    /** Refuses a handler without method or without exception type. */
    public ExceptionHandlerMethod {
        Objects.requireNonNull(method, "method");
        Objects.requireNonNull(exceptionType, "exceptionType");
    }

    /** @return this handler as a phase method, for the code that invokes every phase the same way */
    public PhaseMethod asPhaseMethod() {
        return new PhaseMethod(Phase.EXCEPTION_HANDLER, method);
    }
}
