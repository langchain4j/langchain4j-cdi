package dev.langchain4j.cdi.agenticai.metadata;

import jakarta.inject.Qualifier;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * A workflow method of an agent.
 *
 * @param phase the phase the method is annotated for
 * @param method the method, as declared on the agent class or inherited by it
 */
public record PhaseMethod(Phase phase, Method method) {

    /** Refuses a phase method without phase or without method. */
    public PhaseMethod {
        Objects.requireNonNull(phase, "phase");
        Objects.requireNonNull(method, "method");
    }

    /**
     * The qualifiers of a parameter. A parameter that has some receives a CDI bean and nothing else: neither the
     * triggering event nor a value an earlier phase returned.
     *
     * @param parameterIndex the index of the parameter
     * @return its annotations that are qualifiers, empty when it has none
     */
    public Set<Annotation> qualifiers(int parameterIndex) {
        Set<Annotation> qualifiers = new LinkedHashSet<>();
        for (Annotation annotation : method.getParameterAnnotations()[parameterIndex]) {
            if (annotation.annotationType().isAnnotationPresent(Qualifier.class)) {
                qualifiers.add(annotation);
            }
        }
        return Collections.unmodifiableSet(qualifiers);
    }
}
