package dev.langchain4j.cdi.agent;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.declarative.TypedKey;
import dev.langchain4j.cdi.spi.RegisterConditionalAgent;
import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.cdi.spi.RegisterParallelAgent;
import dev.langchain4j.cdi.spi.RegisterParallelMapperAgent;
import dev.langchain4j.cdi.spi.RegisterPlannerAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import jakarta.enterprise.context.RequestScoped;
import org.junit.jupiter.api.Test;

/**
 * Tests that each {@code ComposedAgentSettings.of} method reads every attribute of its annotation into the matching
 * component: each attribute has a distinct value, so that a swapped argument fails.
 */
class ComposedAgentSettingsTest {

    static class ResultKey implements TypedKey<String> {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            name = "sequence-name",
            description = "sequence-description",
            outputKey = "sequence-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"sequence-subAgent1", "sequence-subAgent2"},
            agentListenerName = "sequence-agentListenerName",
            errorHandlerName = "sequence-errorHandlerName",
            outputProviderName = "sequence-outputProviderName",
            beforeCallName = "sequence-beforeCallName",
            compensateOnError = true,
            activationConditionName = "sequence-activationConditionName",
            activationConditionDescription = "sequence-activationConditionDescription",
            defaultMemoryIdSupplierName = "sequence-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface SequenceInterface {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterLoopAgent(
            name = "loop-name",
            description = "loop-description",
            outputKey = "loop-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"loop-subAgent1", "loop-subAgent2"},
            agentListenerName = "loop-agentListenerName",
            errorHandlerName = "loop-errorHandlerName",
            outputProviderName = "loop-outputProviderName",
            beforeCallName = "loop-beforeCallName",
            compensateOnError = true,
            activationConditionName = "loop-activationConditionName",
            activationConditionDescription = "loop-activationConditionDescription",
            defaultMemoryIdSupplierName = "loop-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface LoopInterface {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelAgent(
            name = "parallel-name",
            description = "parallel-description",
            outputKey = "parallel-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"parallel-subAgent1", "parallel-subAgent2"},
            agentListenerName = "parallel-agentListenerName",
            errorHandlerName = "parallel-errorHandlerName",
            outputProviderName = "parallel-outputProviderName",
            beforeCallName = "parallel-beforeCallName",
            compensateOnError = true,
            activationConditionName = "parallel-activationConditionName",
            activationConditionDescription = "parallel-activationConditionDescription",
            defaultMemoryIdSupplierName = "parallel-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface ParallelInterface {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelMapperAgent(
            itemsKey = "items",
            name = "parallelMapper-name",
            description = "parallelMapper-description",
            outputKey = "parallelMapper-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"parallelMapper-subAgent1", "parallelMapper-subAgent2"},
            agentListenerName = "parallelMapper-agentListenerName",
            errorHandlerName = "parallelMapper-errorHandlerName",
            outputProviderName = "parallelMapper-outputProviderName",
            beforeCallName = "parallelMapper-beforeCallName",
            compensateOnError = true,
            activationConditionName = "parallelMapper-activationConditionName",
            activationConditionDescription = "parallelMapper-activationConditionDescription",
            defaultMemoryIdSupplierName = "parallelMapper-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface ParallelMapperInterface {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            name = "conditional-name",
            description = "conditional-description",
            outputKey = "conditional-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"conditional-subAgent1", "conditional-subAgent2"},
            agentListenerName = "conditional-agentListenerName",
            errorHandlerName = "conditional-errorHandlerName",
            outputProviderName = "conditional-outputProviderName",
            beforeCallName = "conditional-beforeCallName",
            compensateOnError = true,
            activationConditionName = "conditional-activationConditionName",
            activationConditionDescription = "conditional-activationConditionDescription",
            defaultMemoryIdSupplierName = "conditional-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface ConditionalInterface {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSupervisorAgent(
            name = "supervisor-name",
            description = "supervisor-description",
            outputKey = "supervisor-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"supervisor-subAgent1", "supervisor-subAgent2"},
            agentListenerName = "supervisor-agentListenerName",
            errorHandlerName = "supervisor-errorHandlerName",
            outputProviderName = "supervisor-outputProviderName",
            beforeCallName = "supervisor-beforeCallName",
            compensateOnError = true,
            activationConditionName = "supervisor-activationConditionName",
            activationConditionDescription = "supervisor-activationConditionDescription",
            defaultMemoryIdSupplierName = "supervisor-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface SupervisorInterface {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterPlannerAgent(
            name = "planner-name",
            description = "planner-description",
            outputKey = "planner-outputKey",
            typedOutputKey = ResultKey.class,
            subAgentNames = {"planner-subAgent1", "planner-subAgent2"},
            agentListenerName = "planner-agentListenerName",
            errorHandlerName = "planner-errorHandlerName",
            outputProviderName = "planner-outputProviderName",
            beforeCallName = "planner-beforeCallName",
            compensateOnError = true,
            activationConditionName = "planner-activationConditionName",
            activationConditionDescription = "planner-activationConditionDescription",
            defaultMemoryIdSupplierName = "planner-defaultMemoryIdSupplierName",
            scope = RequestScoped.class)
    interface PlannerInterface {}

    @Test
    void of_Sequence_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "sequence",
                ComposedAgentSettings.of(SequenceInterface.class.getAnnotation(RegisterSequenceAgent.class)));
    }

    @Test
    void of_Loop_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "loop", ComposedAgentSettings.of(LoopInterface.class.getAnnotation(RegisterLoopAgent.class)));
    }

    @Test
    void of_Parallel_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "parallel",
                ComposedAgentSettings.of(ParallelInterface.class.getAnnotation(RegisterParallelAgent.class)));
    }

    @Test
    void of_ParallelMapper_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "parallelMapper",
                ComposedAgentSettings.of(
                        ParallelMapperInterface.class.getAnnotation(RegisterParallelMapperAgent.class)));
    }

    @Test
    void of_Conditional_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "conditional",
                ComposedAgentSettings.of(ConditionalInterface.class.getAnnotation(RegisterConditionalAgent.class)));
    }

    @Test
    void of_Supervisor_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "supervisor",
                ComposedAgentSettings.of(SupervisorInterface.class.getAnnotation(RegisterSupervisorAgent.class)));
    }

    @Test
    void of_Planner_readsEveryAttribute() {
        assertReadsEveryAttribute(
                "planner", ComposedAgentSettings.of(PlannerInterface.class.getAnnotation(RegisterPlannerAgent.class)));
    }

    @Test
    void withSubAgentNames_replacesOnlyTheSubAgents() {
        ComposedAgentSettings settings = ComposedAgentSettings.of(
                        SequenceInterface.class.getAnnotation(RegisterSequenceAgent.class))
                .withSubAgentNames(new String[] {"other"});

        assertArrayEquals(new String[] {"other"}, settings.subAgentNames());
        assertReadsEveryAttribute(
                "sequence", settings.withSubAgentNames(new String[] {"sequence-subAgent1", "sequence-subAgent2"}));
    }

    private static void assertReadsEveryAttribute(String prefix, ComposedAgentSettings settings) {
        assertEquals(prefix + "-name", settings.name());
        assertEquals(prefix + "-description", settings.description());
        assertEquals(prefix + "-outputKey", settings.outputKey());
        assertEquals(ResultKey.class, settings.typedOutputKey());
        assertArrayEquals(new String[] {prefix + "-subAgent1", prefix + "-subAgent2"}, settings.subAgentNames());
        assertEquals(prefix + "-agentListenerName", settings.agentListenerName());
        assertEquals(prefix + "-errorHandlerName", settings.errorHandlerName());
        assertEquals(prefix + "-outputProviderName", settings.outputProviderName());
        assertEquals(prefix + "-beforeCallName", settings.beforeCallName());
        assertTrue(settings.compensateOnError());
        assertEquals(prefix + "-activationConditionName", settings.activationConditionName());
        assertEquals(prefix + "-activationConditionDescription", settings.activationConditionDescription());
        assertEquals(prefix + "-defaultMemoryIdSupplierName", settings.defaultMemoryIdSupplierName());
        assertEquals(RequestScoped.class, settings.scope());
    }
}
