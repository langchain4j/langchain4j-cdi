package dev.langchain4j.cdi.agenticai.portableextension;

import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.agenticai.metadata.TriggerMethod;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowEngine;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.event.TransactionPhase;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.ObserverMethod;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.Set;

/**
 * The observer that starts the workflow of an agent when its triggering event is fired. It observes what the
 * {@code @Trigger} method would observe if the container had kept it as an observer method.
 *
 * <p>It is an {@link ObserverMethod} of its own, and not one built with the observer configurator of the container, so
 * that a failed workflow reaches the code that fired the event as an {@code ObserverException} whose cause is the
 * exception of the phase. Weld wraps whatever the callback of a configured observer throws in one more
 * {@code ObserverException}, and throws what such an observer as this one throws as it is.
 */
final class TriggerObserver implements ObserverMethod<Object> {

    private final WorkflowEngine engine;
    private final AgentMetadata agent;
    private final Bean<?> bean;
    private final TriggerMethod trigger;
    private final Set<Annotation> qualifiers;

    TriggerObserver(WorkflowEngine engine, AgentMetadata agent, Bean<?> bean) {
        this.engine = engine;
        this.agent = agent;
        this.bean = bean;
        this.trigger = agent.trigger();
        this.qualifiers = trigger.qualifiers();
    }

    @Override
    public void notify(Object event) {
        try {
            engine.run(agent, bean, event);
        } catch (WorkflowFailedException e) {
            throw WorkflowEngine.observerException(e);
        }
    }

    @Override
    public Class<?> getBeanClass() {
        return agent.agentClass();
    }

    @Override
    public Type getObservedType() {
        return trigger.eventType();
    }

    @Override
    public Set<Annotation> getObservedQualifiers() {
        return qualifiers;
    }

    /** The engine also checks it: a container may not apply the reception of an observer that is not a method. */
    @Override
    public Reception getReception() {
        return trigger.reception();
    }

    @Override
    public TransactionPhase getTransactionPhase() {
        return trigger.transactionPhase();
    }

    @Override
    public int getPriority() {
        return trigger.priority();
    }

    @Override
    public boolean isAsync() {
        return trigger.async();
    }

    @Override
    public String toString() {
        return "Trigger of agent " + agent.name() + " [" + trigger.method() + "]";
    }
}
