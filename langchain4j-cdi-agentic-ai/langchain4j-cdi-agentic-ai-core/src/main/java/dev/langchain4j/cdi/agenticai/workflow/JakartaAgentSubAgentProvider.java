package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.planner.AgentArgument;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.cdi.agent.spi.SubAgentExecutorProvider;
import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.SubAgent;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.aiservice.CdiLookupHelper;
import jakarta.ai.agent.Agent;
import jakarta.enterprise.inject.Instance;
import java.lang.invoke.MethodType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Lets an agent of Jakarta Agentic AI be a sub-agent of a LangChain4j topology: its workflow runs through the
 * {@link WorkflowEngine}, started with a value of the {@code AgenticScope}, see {@link SubAgent}.
 *
 * <p>Loaded by {@code langchain4j-cdi-core} with {@link java.util.ServiceLoader}, when a topology names a bean that is
 * not a LangChain4j agent.
 */
public final class JakartaAgentSubAgentProvider implements SubAgentExecutorProvider {

    @Override
    public Optional<Object> subAgentFor(Candidate candidate) {
        Class<?> agentClass = agentClass(candidate.bean().getClass());
        if (agentClass == null) {
            return Optional.empty();
        }
        WorkflowEngine engine = engine(candidate.lookup());
        AgentMetadata agent = engine == null ? null : engine.agent(agentClass).orElse(null);
        if (agent == null) {
            throw new IllegalStateException(agentClass.getName() + " is annotated with jakarta.ai.agent.Agent but is"
                    + " not an agent of this CDI container, and cannot be a sub-agent: the Jakarta Agentic AI extension"
                    + " of langchain4j-cdi is not active, or the class is not an enabled bean");
        }

        SubAgent settings = agentClass.getAnnotation(SubAgent.class);
        String inputKey = settings == null ? "" : resolved(settings.inputKey());
        String outputKey = settings == null ? "" : resolved(settings.outputKey());
        Class<?> outputType = settings == null ? Object.class : box(settings.outputType());
        Type eventType = agent.trigger().eventType();
        Class<?> eventClass = rawType(eventType);
        String writtenKey = outputKey.isEmpty() ? agent.name() : outputKey;
        // Declared in both cases, so that a topology that plans (supervisor, planner) knows what the agent takes, and
        // so that LangChain4j converts a value a model produced into the event type. Not required when it is not
        // named by the application: the event is then also looked for by its type.
        String readKey = inputKey.isEmpty() ? defaultInputKey(eventClass) : inputKey;
        AgentArgument input = inputKey.isEmpty()
                ? new AgentArgument(eventType, readKey, null, true)
                : new AgentArgument(eventType, readKey);

        return Optional.of(AgenticServices.nonAiAgentBuilder(scope ->
                        run(engine, agent, scope, readKey, !inputKey.isEmpty(), writtenKey, eventClass, outputType))
                .name(agent.name())
                .description(agent.description())
                .inputs(input)
                .outputKey(writtenKey)
                .outputType(outputType)
                .build());
    }

    private static Object run(
            WorkflowEngine engine,
            AgentMetadata agent,
            AgenticScope scope,
            String inputKey,
            boolean inputKeyDeclared,
            String outputKey,
            Class<?> eventClass,
            Class<?> outputType)
            throws Exception {
        // By default the key of the event may be the one the agent writes its result under: that is not its event
        Object event = !inputKeyDeclared && inputKey.equals(outputKey) ? null : scope.readState(inputKey);
        if (!eventClass.isInstance(event)) {
            if (inputKeyDeclared || event != null) {
                throw new IllegalStateException("Agent " + agent.name() + " is triggered by a "
                        + eventClass.getName() + ", and the value of \"" + inputKey + "\" in the agentic scope is "
                        + (event == null ? "missing" : "a " + event.getClass().getName()));
            }
            event = eventByType(agent, scope, eventClass, inputKey, outputKey);
        }
        WorkflowState state;
        try {
            state = engine.run(agent.agentClass(), event);
        } catch (WorkflowFailedException e) {
            // The topology, and its error handler, are given what the phase threw: they know which agent failed
            Throwable failure = e.failure();
            if (failure instanceof Exception exception) {
                throw exception;
            }
            if (failure instanceof Error error) {
                throw error;
            }
            throw e;
        }
        if (!state.completed()) {
            // Stopped by a decision, or not started: the workflow has no result. LangChain4j then removes the output
            // key, so that what an earlier run wrote is not taken for the result of this one.
            return null;
        }
        Optional<?> result = outputType == Object.class ? state.lastResult() : state.lastResult(outputType);
        return result.orElse(null);
    }

    /**
     * @return the one value of the scope that is of the event type; what this agent wrote itself, when it ran before as
     *     in a loop, is not a candidate
     */
    private static Object eventByType(
            AgentMetadata agent, AgenticScope scope, Class<?> eventClass, String inputKey, String outputKey) {
        List<String> keys = new ArrayList<>();
        Object event = null;
        for (Map.Entry<String, Object> entry : scope.state().entrySet()) {
            Object value = entry.getValue();
            if (entry.getKey().equals(outputKey) || !eventClass.isInstance(value)) {
                continue;
            }
            if (keys.isEmpty()) {
                event = value;
                keys.add(entry.getKey());
            } else if (!value.equals(event)) {
                keys.add(entry.getKey());
            }
        }
        if (keys.size() != 1) {
            throw new IllegalStateException("Agent " + agent.name() + " is triggered by a " + eventClass.getName()
                    + ", the agentic scope has no \"" + inputKey + "\""
                    + (keys.isEmpty()
                            ? " and holds no value of that type (its keys: "
                                    + scope.state().keySet() + ")"
                            : " and holds several values of that type, under the keys " + keys)
                    + ": name the key of its event with @SubAgent(inputKey = ...) on "
                    + agent.agentClass().getName());
        }
        return event;
    }

    /** @return the key an event is looked for when none is named: {@code order} for an {@code Order} */
    static String defaultInputKey(Class<?> eventClass) {
        String simpleName = eventClass.getSimpleName();
        return simpleName.isEmpty() || eventClass.isArray()
                ? "event"
                : Character.toLowerCase(simpleName.charAt(0)) + simpleName.substring(1);
    }

    /** @return the class annotated with {@code @Agent}: the class of the bean, or the one its client proxy extends */
    private static Class<?> agentClass(Class<?> beanClass) {
        for (Class<?> type = beanClass; type != null && type != Object.class; type = type.getSuperclass()) {
            if (type.isAnnotationPresent(Agent.class)) {
                return type;
            }
        }
        return null;
    }

    /** The runner of the application is the engine: only its public face is a bean type. */
    private static WorkflowEngine engine(Instance<Object> lookup) {
        if (lookup == null) {
            return null;
        }
        Instance<AgentRunner> runner = lookup.select(AgentRunner.class);
        return runner.isResolvable() && runner.get() instanceof WorkflowEngine engine ? engine : null;
    }

    private static String resolved(String value) {
        String resolved = CdiLookupHelper.resolveExpression(value);
        return resolved == null ? "" : resolved.strip();
    }

    private static Class<?> box(Class<?> type) {
        return MethodType.methodType(type).wrap().returnType();
    }

    private static Class<?> rawType(Type type) {
        if (type instanceof Class<?> clazz) {
            return box(clazz);
        }
        if (type instanceof ParameterizedType parameterized) {
            return (Class<?>) parameterized.getRawType();
        }
        return Object.class;
    }
}
