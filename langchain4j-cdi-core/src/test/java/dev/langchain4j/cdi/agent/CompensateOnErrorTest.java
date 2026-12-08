package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.InternalAgent;
import dev.langchain4j.agentic.planner.Planner;
import dev.langchain4j.cdi.spi.RegisterConditionalAgent;
import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.cdi.spi.RegisterParallelAgent;
import dev.langchain4j.cdi.spi.RegisterParallelMapperAgent;
import dev.langchain4j.cdi.spi.RegisterPlannerAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/** Tests the {@code compensateOnError} attribute of the composed agent annotations. */
class CompensateOnErrorTest {

    public static class Worker {

        @Agent(outputKey = "result")
        public String work() {
            return "done";
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"worker"},
            compensateOnError = true)
    interface CompensatingSequence {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterLoopAgent(
            subAgentNames = {"worker"},
            compensateOnError = true)
    interface CompensatingLoop {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelAgent(
            subAgentNames = {"worker"},
            compensateOnError = true)
    interface CompensatingParallel {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelMapperAgent(
            subAgentNames = {"worker"},
            itemsKey = "items",
            compensateOnError = true)
    interface CompensatingMapper {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            subAgentNames = {"worker"},
            compensateOnError = true)
    interface CompensatingConditional {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterPlannerAgent(
            subAgentNames = {"worker"},
            plannerName = "planner",
            compensateOnError = true)
    interface CompensatingPlanner {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSupervisorAgent(
            subAgentNames = {"worker"},
            chatModelName = "chatModel",
            compensateOnError = true)
    interface CompensatingSupervisor {
        String run(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(subAgentNames = {"worker"})
    interface DefaultSequence {
        String run(@V("input") String input);
    }

    static Stream<Class<?>> compensatingAgents() {
        return Stream.of(
                CompensatingSequence.class,
                CompensatingLoop.class,
                CompensatingParallel.class,
                CompensatingMapper.class,
                CompensatingConditional.class,
                CompensatingPlanner.class,
                CompensatingSupervisor.class);
    }

    @ParameterizedTest
    @MethodSource("compensatingAgents")
    void compensateOnError_isSetOnTheAgent(Class<?> agentType) {
        assertTrue(((InternalAgent) CommonAgentCreator.create(lookupWithBeans(), agentType)).compensateOnError());
    }

    @Test
    void compensateOnError_isOffByDefault() {
        assertFalse(((InternalAgent) CommonAgentCreator.create(lookupWithBeans(), DefaultSequence.class))
                .compensateOnError());
    }

    private static Instance<Object> lookupWithBeans() {
        Instance<Object> lookup = lookup();
        bind(lookup, "worker", new Worker());
        bind(lookup, "planner", Planner.class, mock(Planner.class));
        bind(lookup, "chatModel", ChatModel.class, mock(ChatModel.class));
        return lookup;
    }
}
