package dev.langchain4j.cdi.agent;

import dev.langchain4j.agentic.declarative.TypedKey;
import dev.langchain4j.cdi.spi.RegisterConditionalAgent;
import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.cdi.spi.RegisterParallelAgent;
import dev.langchain4j.cdi.spi.RegisterParallelMapperAgent;
import dev.langchain4j.cdi.spi.RegisterPlannerAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import java.lang.annotation.Annotation;

/**
 * The attributes that the annotations of the 7 composed topologies (sequence, loop, parallel, parallel mapper,
 * conditional, supervisor and planner) have in common, read once so that every topology applies them the same way. The
 * annotations cannot share a supertype, so each one has its own {@code of} method.
 *
 * @param name the name attribute
 * @param description the description attribute
 * @param outputKey the outputKey attribute
 * @param typedOutputKey the typedOutputKey attribute
 * @param subAgentNames the subAgentNames attribute
 * @param agentListenerName the agentListenerName attribute
 * @param errorHandlerName the errorHandlerName attribute
 * @param outputProviderName the outputProviderName attribute
 * @param beforeCallName the beforeCallName attribute
 * @param compensateOnError the compensateOnError attribute
 * @param activationConditionName the activationConditionName attribute
 * @param activationConditionDescription the activationConditionDescription attribute
 * @param defaultMemoryIdSupplierName the defaultMemoryIdSupplierName attribute
 * @param scope the CDI scope of the agent bean
 */
record ComposedAgentSettings(
        String name,
        String description,
        String outputKey,
        Class<? extends TypedKey<?>> typedOutputKey,
        String[] subAgentNames,
        String agentListenerName,
        String errorHandlerName,
        String outputProviderName,
        String beforeCallName,
        boolean compensateOnError,
        String activationConditionName,
        String activationConditionDescription,
        String defaultMemoryIdSupplierName,
        Class<? extends Annotation> scope) {

    /**
     * @param subAgentNames the names of the sub-agents to add, instead of those of the annotation
     * @return a copy of these settings with other sub-agents
     */
    ComposedAgentSettings withSubAgentNames(String[] subAgentNames) {
        return new ComposedAgentSettings(
                name,
                description,
                outputKey,
                typedOutputKey,
                subAgentNames,
                agentListenerName,
                errorHandlerName,
                outputProviderName,
                beforeCallName,
                compensateOnError,
                activationConditionName,
                activationConditionDescription,
                defaultMemoryIdSupplierName,
                scope);
    }

    static ComposedAgentSettings of(RegisterSequenceAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }

    static ComposedAgentSettings of(RegisterLoopAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }

    static ComposedAgentSettings of(RegisterParallelAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }

    static ComposedAgentSettings of(RegisterParallelMapperAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }

    static ComposedAgentSettings of(RegisterConditionalAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }

    static ComposedAgentSettings of(RegisterSupervisorAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }

    static ComposedAgentSettings of(RegisterPlannerAgent ann) {
        return new ComposedAgentSettings(
                ann.name(),
                ann.description(),
                ann.outputKey(),
                ann.typedOutputKey(),
                ann.subAgentNames(),
                ann.agentListenerName(),
                ann.errorHandlerName(),
                ann.outputProviderName(),
                ann.beforeCallName(),
                ann.compensateOnError(),
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                ann.defaultMemoryIdSupplierName(),
                ann.scope());
    }
}
