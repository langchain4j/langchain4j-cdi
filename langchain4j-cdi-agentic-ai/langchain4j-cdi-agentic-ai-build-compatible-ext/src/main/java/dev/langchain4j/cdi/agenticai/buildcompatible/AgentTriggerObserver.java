package dev.langchain4j.cdi.agenticai.buildcompatible;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowEngine;
import jakarta.enterprise.event.ObserverException;
import jakarta.enterprise.inject.build.compatible.spi.Parameters;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticObserver;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.enterprise.inject.spi.EventContext;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The observer of the triggering event of an agent: it runs the workflow of the agent, on the thread that notifies it.
 *
 * <p>A workflow that fails is reported to the code that fired the event as an {@code ObserverException} whose cause is
 * the exception the phase threw, as the specification of Jakarta Agentic AI wants it.
 */
public class AgentTriggerObserver implements SyntheticObserver<Object> {

    /** The parameter that holds the class of the agent. */
    static final String AGENT_CLASS = "agentClass";

    private static final Map<AgentRunner, Boolean> CONTAINER_WRAPS = Collections.synchronizedMap(new WeakHashMap<>());

    /** Creates a new instance. */
    public AgentTriggerObserver() {}

    @Override
    public void observe(EventContext<Object> event, Parameters params) throws Exception {
        BeanManager beanManager = CDI.current().getBeanManager();
        AgentRunner engine = AgentRunnerCreator.engine(beanManager);
        try {
            engine.run(params.get(AGENT_CLASS, Class.class), event.getEvent());
        } catch (WorkflowFailedException e) {
            throw failure(e, containerWraps(engine, beanManager));
        }
    }

    /**
     * What to throw for a failed workflow, so that the code that fired the event gets one {@code ObserverException}
     * around the exception of the phase.
     *
     * @param containerWraps whether the container itself wraps what a synthetic observer throws in an
     *     {@code ObserverException}
     */
    static Exception failure(WorkflowFailedException failed, boolean containerWraps) {
        Throwable failure = failed.failure();
        if (failure instanceof Error error) {
            throw error;
        }
        if (!containerWraps) {
            return WorkflowEngine.observerException(failed);
        }
        // The container adds the ObserverException: one that is already there, from the event a phase fired for another
        // workflow, is not to be wrapped again
        if (failure instanceof ObserverException && failure.getCause() instanceof Exception cause) {
            return cause;
        }
        return failure instanceof Exception exception ? exception : failed;
    }

    /** Asked once for each engine, that is for each container, the first time a workflow fails. */
    private static boolean containerWraps(AgentRunner engine, BeanManager beanManager) {
        return CONTAINER_WRAPS.computeIfAbsent(engine, key -> ObserverExceptionProbe.containerWraps(beanManager));
    }
}
