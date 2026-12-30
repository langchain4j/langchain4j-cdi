package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadataReader;
import dev.langchain4j.cdi.agenticai.metadata.ExceptionHandlerMethod;
import dev.langchain4j.cdi.agenticai.metadata.Phase;
import dev.langchain4j.cdi.agenticai.metadata.PhaseMethod;
import jakarta.ai.agent.Result;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.event.ObserverException;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Runs the workflow of an agent: its trigger, its decisions and actions in order, then its outcome, with the exception
 * handlers of the agent applied to what the phases throw.
 *
 * <p>Every phase is invoked on the container-managed instance of the agent, so interceptors apply to it.
 *
 * <p>An engine is thread-safe and meant to be shared: one for each CDI container.
 */
public final class WorkflowEngine implements AgentRunner, AutoCloseable {

    /**
     * The name of the {@link AgentRunner} bean of the build-compatible extension. A bean that is only looked up needs a
     * name to be kept by Quarkus, and the portable extension looks for it to refuse an application that has both.
     */
    public static final String AGENT_RUNNER_BEAN_NAME = "dev.langchain4j.cdi.agenticai.AgentRunner";

    private final BeanManager beanManager;
    private final PhaseInvoker invoker;
    private final Map<Class<?>, Bean<?>> agentBeans = new ConcurrentHashMap<>();
    private final Map<Class<?>, AgentMetadata> agents = new ConcurrentHashMap<>();

    /** @param beanManager resolves the agent bean and the beans its workflow methods take as parameters */
    public WorkflowEngine(BeanManager beanManager) {
        this.beanManager = Objects.requireNonNull(beanManager, "beanManager");
        this.invoker = new PhaseInvoker(beanManager);
    }

    /**
     * Makes an agent known by its class, for {@link #run(Class, Object)}, the {@link AgentRunner} that applications and
     * the sub-agent bridge use. The CDI extensions register the agents of the application once they are validated.
     *
     * @param agent the agent, valid
     * @param bean the bean of the agent
     */
    public void register(AgentMetadata agent, Bean<?> bean) {
        requireValid(agent);
        Objects.requireNonNull(bean, "bean");
        // The bean first: an agent that is known can be run
        agentBeans.put(agent.agentClass(), bean);
        agents.put(agent.agentClass(), agent);
    }

    /**
     * Reads an agent from its class and makes it known, for the extensions that only have the classes of the agents
     * when the engine is created: the bean of the agent is the enabled bean of that class.
     *
     * @param agentClass a class annotated with {@code jakarta.ai.agent.Agent}
     * @return the agent
     * @throws IllegalStateException when the class has no enabled bean, or several, or when the agent is not valid
     */
    public AgentMetadata register(Class<?> agentClass) {
        Bean<?> bean = resolveAgentBean(agentClass);
        AgentMetadata agent = AgentMetadataReader.read(agentClass, bean::getScope);
        if (!agent.isValid()) {
            throw new IllegalStateException(
                    "Agent " + agentClass.getName() + " is not valid: " + String.join("; ", agent.errors()));
        }
        register(agent, bean);
        return agent;
    }

    /**
     * @param agentClass a class annotated with {@code jakarta.ai.agent.Agent}
     * @return the agent of that class, empty when it is not a registered agent of the application
     */
    public Optional<AgentMetadata> agent(Class<?> agentClass) {
        return Optional.ofNullable(agents.get(agentClass));
    }

    /** Runs the workflow of an agent made known with {@link #register(AgentMetadata, Bean)}. */
    @Override
    public WorkflowState run(Class<?> agentClass, Object event) {
        AgentMetadata agent = agents.get(agentClass);
        if (agent == null) {
            throw new IllegalArgumentException(agentClass.getName() + " is not an agent of this application");
        }
        return run(agent, agentBeans.get(agentClass), event);
    }

    /**
     * Runs the workflow of an agent for an event, on the calling thread, and returns when the workflow has ended.
     *
     * <p>The bean of the agent is the enabled bean whose bean class is the agent class, whatever its qualifiers and its
     * bean types.
     *
     * @param agent the agent
     * @param event the triggering event
     * @return the state the workflow ended with, see {@link #run(AgentMetadata, Bean, Object)}
     * @throws IllegalStateException when the container has no bean, or several, for the agent class
     */
    public WorkflowState run(AgentMetadata agent, Object event) {
        requireValid(agent);
        return run(agent, agentBean(agent), event);
    }

    /**
     * Runs the workflow of an agent for an event, on the calling thread, and returns when the workflow has ended.
     *
     * <p>The workflow runs in a {@link WorkflowRun} of its own, with its own {@code @WorkflowScoped} beans, whatever
     * the scope of the agent and whether or not another workflow is in progress on the thread.
     *
     * @param agent the agent
     * @param bean the bean of the agent
     * @param event the triggering event, not {@code null}
     * @return the state the workflow ended with: {@link WorkflowState.Status#COMPLETED} when it reached its end,
     *     {@code STOPPED} when a decision stopped it, {@code SKIPPED} when it did not start. It stays readable after
     *     the run has ended and its workflow-scoped beans are destroyed
     * @throws IllegalArgumentException when the agent is not valid
     * @throws WorkflowFailedException when a phase throws an exception that no handler of the agent recovers from, or
     *     cannot be invoked; its cause is the exception. An {@link Error} is thrown as it is
     */
    public WorkflowState run(AgentMetadata agent, Bean<?> bean, Object event) {
        requireValid(agent);
        Objects.requireNonNull(bean, "bean");
        Objects.requireNonNull(event, "event");
        if (agent.trigger().reception() == Reception.IF_EXISTS && !exists(bean)) {
            return DefaultWorkflowState.skipped(event);
        }
        DefaultWorkflowRun run = WorkflowContext.begin(agent, event);
        Throwable failure = null;
        try {
            execute(agent, bean, run);
            return run.state();
        } catch (Error e) {
            run.state().end(WorkflowState.Status.FAILED);
            failure = e;
            throw e;
        } catch (Throwable e) {
            run.state().end(WorkflowState.Status.FAILED);
            WorkflowFailedException failed = new WorkflowFailedException(agent.name(), run.state(), e);
            failure = failed;
            throw failed;
        } finally {
            try {
                WorkflowContext.end(run);
            } catch (RuntimeException | Error endFailure) {
                if (failure == null) {
                    throw endFailure;
                }
                // The failure of the workflow is the one to report
                failure.addSuppressed(endFailure);
            }
        }
    }

    /** Releases what the engine holds. To call when the container shuts down; the engine is not usable afterwards. */
    @Override
    public void close() {
        invoker.close();
        agents.clear();
        agentBeans.clear();
    }

    /**
     * The failure of a workflow as the code that fired the triggering event is to see it: an {@code ObserverException}
     * whose cause is the exception the phase threw. When that exception is itself an {@code ObserverException}, as when
     * the phase fired the event of another workflow that failed, it is returned as it is.
     *
     * <p>For the observers of containers that throw what an observer throws as it is. A container that wraps it (Weld
     * does, for the observers made with its observer configurator) is to be given the
     * {@linkplain WorkflowFailedException#failure() failure} itself.
     *
     * @param failed the failure of the workflow
     * @return the exception to throw from the observer
     */
    public static ObserverException observerException(WorkflowFailedException failed) {
        Throwable failure = failed.failure();
        return failure instanceof ObserverException observerException
                ? observerException
                : new ObserverException(failure);
    }

    private static void requireValid(AgentMetadata agent) {
        Objects.requireNonNull(agent, "agent");
        if (!agent.isValid()) {
            throw new IllegalArgumentException(
                    "Agent " + agent.agentClass().getName() + " is not valid: " + String.join("; ", agent.errors()));
        }
    }

    private void execute(AgentMetadata agent, Bean<?> bean, DefaultWorkflowRun run) throws Throwable {
        DefaultWorkflowState state = run.state();
        PhaseMethod trigger = agent.trigger().asPhaseMethod();
        state.add(phase(trigger, agent, bean, run).value, trigger.method().getGenericReturnType());
        for (PhaseMethod step : agent.steps()) {
            Outcome outcome = phase(step, agent, bean, run);
            boolean decision = step.phase() == Phase.DECISION && !outcome.failed;
            // A boolean only steers the workflow: it is not a value for the later phases
            if (!decision || !(outcome.value instanceof Boolean)) {
                state.add(outcome.value, step.method().getGenericReturnType());
            }
            if (decision && stops(step, outcome.value)) {
                state.end(WorkflowState.Status.STOPPED);
                return;
            }
        }
        if (agent.outcome() != null) {
            phase(agent.outcome(), agent, bean, run);
        }
        state.end(WorkflowState.Status.COMPLETED);
    }

    private static boolean stops(PhaseMethod decision, Object value) {
        if (value instanceof Boolean goOn) {
            return !goOn;
        }
        if (value instanceof Result result) {
            return !result.success();
        }
        return value == null && decision.method().getReturnType() != void.class;
    }

    /**
     * Invokes a phase. When it throws, the most specific exception handler of the agent for what it threw is invoked;
     * if that handler returns, the phase has failed without result and the workflow goes on.
     *
     * <p>A phase that could not be invoked at all (see {@link PhaseNotInvokedException}) is not a matter for the
     * handlers: the cause ends the workflow.
     *
     * @throws Throwable what the phase threw when the agent has no handler for it, or what the handler threw: the
     *     exceptions of handlers are not handled
     */
    private Outcome phase(PhaseMethod phase, AgentMetadata agent, Bean<?> bean, DefaultWorkflowRun run)
            throws Throwable {
        Throwable thrown;
        try {
            return new Outcome(invoker.invoke(phase, bean, run, null), false);
        } catch (PhaseNotInvokedException e) {
            throw e.getCause();
        } catch (Throwable e) {
            thrown = e;
        }
        ExceptionHandlerMethod handler = handlerFor(agent, thrown);
        if (handler == null) {
            throw thrown;
        }
        try {
            invoker.invoke(handler.asPhaseMethod(), bean, run, thrown);
        } catch (Throwable e) {
            Throwable handlerFailure = e instanceof PhaseNotInvokedException ? e.getCause() : e;
            if (handlerFailure != thrown) {
                // What the handler was handling is not lost
                handlerFailure.addSuppressed(thrown);
            }
            throw handlerFailure;
        }
        return new Outcome(null, true);
    }

    /**
     * @return the handler with the most specific exception type among those that apply to the exception; {@code null}
     *     when none applies
     */
    private static ExceptionHandlerMethod handlerFor(AgentMetadata agent, Throwable thrown) {
        ExceptionHandlerMethod best = null;
        for (ExceptionHandlerMethod handler : agent.exceptionHandlers()) {
            if (handler.exceptionType().isInstance(thrown)
                    && (best == null
                            || (best.exceptionType() != handler.exceptionType()
                                    && best.exceptionType().isAssignableFrom(handler.exceptionType())))) {
                best = handler;
            }
        }
        return best;
    }

    private boolean exists(Bean<?> bean) {
        try {
            return beanManager.getContext(bean.getScope()).get(bean) != null;
        } catch (ContextNotActiveException e) {
            return false;
        }
    }

    private Bean<?> agentBean(AgentMetadata agent) {
        return agentBeans.computeIfAbsent(agent.agentClass(), this::resolveAgentBean);
    }

    private Bean<?> resolveAgentBean(Class<?> agentClass) {
        Set<Bean<?>> beans = ofClass(agentClass, beanManager.getBeans(agentClass, Any.Literal.INSTANCE));
        if (beans.isEmpty()) {
            // The agent class is not among the types of its bean: @Typed
            beans = ofClass(agentClass, beanManager.getBeans(Object.class, Any.Literal.INSTANCE));
        }
        if (beans.isEmpty()) {
            throw new IllegalStateException("Agent " + agentClass.getName() + " is not a bean of this CDI container");
        }
        try {
            return beanManager.resolve(beans);
        } catch (RuntimeException e) {
            throw new IllegalStateException("Agent " + agentClass.getName() + " has several beans: " + beans, e);
        }
    }

    private static Set<Bean<?>> ofClass(Class<?> agentClass, Set<Bean<?>> beans) {
        return beans.stream().filter(bean -> bean.getBeanClass() == agentClass).collect(Collectors.toSet());
    }

    /** What a phase ended with: its value, or a failure that a handler took care of. */
    private record Outcome(Object value, boolean failed) {}
}
