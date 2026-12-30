package dev.langchain4j.cdi.agenticai.metadata;

import jakarta.annotation.Priority;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.spi.ObserverMethod;
import jakarta.inject.Qualifier;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * The {@code @Trigger} method of an agent.
 *
 * @param method the trigger method
 * @param eventParameterIndex the position of the parameter that receives the triggering event: the one annotated with
 *     {@code @Observes} when there is one, else the first parameter that is not a {@code LargeLanguageModel}
 */
public record TriggerMethod(Method method, int eventParameterIndex) {

    /** Checks that the method has a parameter at the position of the event. */
    public TriggerMethod {
        Objects.requireNonNull(method, "method");
        if (eventParameterIndex < 0 || eventParameterIndex >= method.getParameterCount()) {
            throw new IllegalArgumentException(
                    method + " has no parameter at position " + eventParameterIndex + " to receive the event");
        }
    }

    /** @return the type of the event that starts the workflow, as the trigger method declares it */
    public Type eventType() {
        return method.getGenericParameterTypes()[eventParameterIndex];
    }

    /** @return the qualifiers of the event parameter: the trigger receives the events that have all of them */
    public Set<Annotation> qualifiers() {
        Set<Annotation> qualifiers = new LinkedHashSet<>();
        for (Annotation annotation : eventParameter().getAnnotations()) {
            if (annotation.annotationType().isAnnotationPresent(Qualifier.class)) {
                qualifiers.add(annotation);
            }
        }
        return Collections.unmodifiableSet(qualifiers);
    }

    /** @return whether the event parameter is annotated with {@code @ObservesAsync} */
    public boolean async() {
        return eventParameter().isAnnotationPresent(ObservesAsync.class);
    }

    /**
     * @return {@code notifyObserver} of the {@code @Observes} or {@code @ObservesAsync} annotation of the event
     *     parameter; {@link Reception#ALWAYS} without annotation
     */
    public Reception reception() {
        Observes observes = eventParameter().getAnnotation(Observes.class);
        if (observes != null) {
            return observes.notifyObserver();
        }
        ObservesAsync observesAsync = eventParameter().getAnnotation(ObservesAsync.class);
        return observesAsync != null ? observesAsync.notifyObserver() : Reception.ALWAYS;
    }

    /**
     * @return {@code during} of the {@code @Observes} annotation of the event parameter;
     *     {@link TransactionPhase#IN_PROGRESS} without it
     */
    public TransactionPhase transactionPhase() {
        Observes observes = eventParameter().getAnnotation(Observes.class);
        return observes != null ? observes.during() : TransactionPhase.IN_PROGRESS;
    }

    /**
     * @return the {@code @Priority} of the event parameter, which orders the observers of an event;
     *     {@link ObserverMethod#DEFAULT_PRIORITY} without it
     */
    public int priority() {
        Priority priority = eventParameter().getAnnotation(Priority.class);
        return priority != null ? priority.value() : ObserverMethod.DEFAULT_PRIORITY;
    }

    private Parameter eventParameter() {
        return method.getParameters()[eventParameterIndex];
    }

    /** @return this trigger as a phase method, for the code that invokes every phase the same way */
    public PhaseMethod asPhaseMethod() {
        return new PhaseMethod(Phase.TRIGGER, method);
    }
}
