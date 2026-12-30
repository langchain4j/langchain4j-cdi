package dev.langchain4j.cdi.agenticai.metadata;

import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * What the workflow engine and the CDI extensions need to know about a class annotated with
 * {@code jakarta.ai.agent.Agent}. Built by {@link AgentMetadataReader}.
 *
 * <p>When {@link #errors()} is not empty the agent is invalid: the extensions report each error as a deployment
 * problem, and the other components are not to be relied on ({@link #trigger()} may be {@code null}).
 *
 * @param agentClass the agent class
 * @param name the name of the agent: {@code @Agent.name()}, or the simple class name with its first letter in lower
 *     case
 * @param description {@code @Agent.description()}, possibly empty
 * @param scope the scope the agent declares, or {@code WorkflowScoped} when it declares none
 * @param trigger the trigger method
 * @param steps the {@code @Decision} and {@code @Action} methods, in the order the workflow runs them
 * @param outcome the {@code @Outcome} method, or {@code null} when the agent has none
 * @param exceptionHandlers the {@code @OnException} methods, in no particular order
 * @param errors what makes the agent invalid, one message per problem; empty for a valid agent
 */
public record AgentMetadata(
        Class<?> agentClass,
        String name,
        String description,
        Class<? extends Annotation> scope,
        TriggerMethod trigger,
        List<PhaseMethod> steps,
        PhaseMethod outcome,
        List<ExceptionHandlerMethod> exceptionHandlers,
        List<String> errors) {

    /**
     * Copies the lists, so that the metadata of an agent cannot change once it is read. Only {@code trigger} (for an
     * invalid agent) and {@code outcome} may be {@code null}.
     */
    public AgentMetadata {
        Objects.requireNonNull(agentClass, "agentClass");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(description, "description");
        Objects.requireNonNull(scope, "scope");
        steps = List.copyOf(Objects.requireNonNull(steps, "steps"));
        exceptionHandlers = List.copyOf(Objects.requireNonNull(exceptionHandlers, "exceptionHandlers"));
        errors = List.copyOf(Objects.requireNonNull(errors, "errors"));
        if (trigger == null && errors.isEmpty()) {
            throw new IllegalArgumentException(
                    "A valid agent has a trigger: " + agentClass.getName() + " has neither trigger nor error");
        }
    }

    /**
     * Every workflow method of the agent: the trigger, the decisions and actions in the order they run, the outcome if
     * there is one, then the exception handlers.
     *
     * @return the methods, empty when the agent has no trigger
     */
    public List<PhaseMethod> phases() {
        List<PhaseMethod> phases = new ArrayList<>();
        if (trigger != null) {
            phases.add(trigger.asPhaseMethod());
        }
        phases.addAll(steps);
        if (outcome != null) {
            phases.add(outcome);
        }
        exceptionHandlers.forEach(handler -> phases.add(handler.asPhaseMethod()));
        return Collections.unmodifiableList(phases);
    }

    /** @return whether the agent can be deployed */
    public boolean isValid() {
        return errors.isEmpty();
    }
}
