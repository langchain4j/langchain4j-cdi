package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.UntypedAgent;
import dev.langchain4j.agentic.declarative.BeforeCall;
import dev.langchain4j.agentic.declarative.ChatModelSupplier;
import dev.langchain4j.agentic.declarative.DecisionModelSupplier;
import dev.langchain4j.agentic.declarative.ExitCondition;
import dev.langchain4j.agentic.declarative.Output;
import dev.langchain4j.agentic.declarative.PlannerSupplier;
import dev.langchain4j.agentic.planner.AgenticSystemConfigurationException;
import dev.langchain4j.agentic.planner.Planner;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.agentic.workflow.ConditionalAgentService;
import dev.langchain4j.agentic.workflow.LoopAgentService;
import dev.langchain4j.agentic.workflow.ParallelAgentService;
import dev.langchain4j.agentic.workflow.SequentialAgentService;
import dev.langchain4j.agentic.workflow.WorkflowAgentsBuilder;
import dev.langchain4j.agentic.workflow.impl.WorkflowAgentsBuilderImpl;
import dev.langchain4j.cdi.spi.RegisterDecisionAgent;
import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.cdi.spi.RegisterPlannerAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.decision.DecisionModel;
import dev.langchain4j.model.decision.response.YesNoAnswer;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import dev.langchain4j.service.decision.Decide;
import jakarta.enterprise.inject.Instance;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Tests the {@code helperNames} attribute: CDI beans used as LangChain4j helper objects of an agent. */
class AgentHelperObjectsTest {

    /** A non-AI sub-agent incrementing the {@code count} state. */
    public static class Counter {

        @Agent(outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    public static class LoopHelpers {

        @ExitCondition
        public boolean done(@V("count") int count) {
            return count >= 3;
        }

        @Output
        public String output(@V("count") int count) {
            return "stopped at " + count;
        }
    }

    public static class SequenceHelpers {

        @BeforeCall
        public void before(AgenticScope scope) {
            scope.writeState("count", 10);
        }

        @Output
        public String output(@V("count") int count) {
            return "count=" + count;
        }
    }

    public static class ModelHelpers {

        @ChatModelSupplier
        public ChatModel chatModel() {
            return new ChatModel() {
                @Override
                public ChatResponse doChat(ChatRequest request) {
                    return ChatResponse.builder()
                            .aiMessage(AiMessage.from("from helper model"))
                            .build();
                }
            };
        }
    }

    public static class PlannerHelpers {

        @PlannerSupplier
        public Planner planner() {
            return mock(Planner.class);
        }
    }

    public static class DecisionHelpers {

        @DecisionModelSupplier
        public DecisionModel decisionModel() {
            return mock(DecisionModel.class);
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterLoopAgent(
            subAgentNames = {"counter"},
            maxIterations = 10,
            helperNames = {"loopHelpers"})
    interface CountingLoop {

        String count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            helperNames = {"sequenceHelpers"})
    interface CountingSequence {

        String count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            helperNames = {"sequenceHelpers"})
    interface SequenceWithStaticOutput {

        String count(@V("count") int count);

        @Output
        static String output(@V("count") int count) {
            return "static count=" + count;
        }
    }

    /** Delegates to the default workflow builders, recording the agent types it creates a builder for. */
    static class RecordingWorkflowAgentsBuilder implements WorkflowAgentsBuilder {

        final List<Class<?>> agentTypes = new ArrayList<>();

        @Override
        public SequentialAgentService<UntypedAgent> sequenceBuilder() {
            return WorkflowAgentsBuilderImpl.INSTANCE.sequenceBuilder();
        }

        @Override
        public <T> SequentialAgentService<T> sequenceBuilder(Class<T> agentServiceClass) {
            agentTypes.add(agentServiceClass);
            return WorkflowAgentsBuilderImpl.INSTANCE.sequenceBuilder(agentServiceClass);
        }

        @Override
        public ParallelAgentService<UntypedAgent> parallelBuilder() {
            return WorkflowAgentsBuilderImpl.INSTANCE.parallelBuilder();
        }

        @Override
        public <T> ParallelAgentService<T> parallelBuilder(Class<T> agentServiceClass) {
            agentTypes.add(agentServiceClass);
            return WorkflowAgentsBuilderImpl.INSTANCE.parallelBuilder(agentServiceClass);
        }

        @Override
        public LoopAgentService<UntypedAgent> loopBuilder() {
            return WorkflowAgentsBuilderImpl.INSTANCE.loopBuilder();
        }

        @Override
        public <T> LoopAgentService<T> loopBuilder(Class<T> agentServiceClass) {
            agentTypes.add(agentServiceClass);
            return WorkflowAgentsBuilderImpl.INSTANCE.loopBuilder(agentServiceClass);
        }

        @Override
        public ConditionalAgentService<UntypedAgent> conditionalBuilder() {
            return WorkflowAgentsBuilderImpl.INSTANCE.conditionalBuilder();
        }

        @Override
        public <T> ConditionalAgentService<T> conditionalBuilder(Class<T> agentServiceClass) {
            agentTypes.add(agentServiceClass);
            return WorkflowAgentsBuilderImpl.INSTANCE.conditionalBuilder(agentServiceClass);
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            helperNames = {"missingHelpers"})
    interface SequenceWithMissingHelper {

        Object count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            chatModelName = "",
            helperNames = {"modelHelpers"})
    public interface AgentWithHelperModel {

        @Agent(description = "echoes its input")
        @UserMessage("Echo {{input}}")
        String process(@V("input") String input);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(helperNames = {"modelHelpers"})
    interface AiServiceWithHelpers {

        String chat(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterPlannerAgent(
            subAgentNames = {"counter"},
            helperNames = {"plannerHelpers"})
    interface PlannerWithHelper {

        String plan(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterPlannerAgent(subAgentNames = {"counter"})
    interface PlannerWithoutPlanner {

        String plan(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterDecisionAgent(
            decisionModelName = "",
            outputKey = "spam",
            helperNames = {"decisionHelpers"})
    public interface DecisionWithHelperModel {

        @Agent
        @Decide("Is this message spam?")
        YesNoAnswer isSpam(@V("message") String message);
    }

    @Test
    void loopAgent_usesExitConditionAndOutputOfHelperBean() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "loopHelpers", new LoopHelpers());

        CountingLoop loop = CommonAgentCreator.create(lookup, CountingLoop.class);

        assertEquals("stopped at 3", loop.count(0));
    }

    @Test
    void sequenceAgent_usesBeforeCallAndOutputOfHelperBean() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "sequenceHelpers", new SequenceHelpers());

        CountingSequence sequence = CommonAgentCreator.create(lookup, CountingSequence.class);

        assertEquals("count=11", sequence.count(0));
    }

    @Test
    void workflowAgentWithHelpers_isBuiltByRegisteredWorkflowAgentsBuilder() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "sequenceHelpers", new SequenceHelpers());
        bind(lookup, "loopHelpers", new LoopHelpers());
        RecordingWorkflowAgentsBuilder recorder = new RecordingWorkflowAgentsBuilder();
        AgenticServices.setWorkflowAgentsBuilder(recorder);
        try {
            CountingSequence sequence = CommonAgentCreator.create(lookup, CountingSequence.class);
            CountingLoop loop = CommonAgentCreator.create(lookup, CountingLoop.class);

            assertEquals(List.of(CountingSequence.class, CountingLoop.class), recorder.agentTypes);
            assertEquals("count=11", sequence.count(0));
            assertEquals("stopped at 3", loop.count(0));
        } finally {
            AgenticServices.setWorkflowAgentsBuilder(WorkflowAgentsBuilderImpl.INSTANCE);
        }
    }

    @Test
    void helperBeanAndStaticInterfaceMethodWithSameAnnotation_failCreation() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "sequenceHelpers", new SequenceHelpers());

        assertThrows(
                AgenticSystemConfigurationException.class,
                () -> CommonAgentCreator.create(lookup, SequenceWithStaticOutput.class));
    }

    @Test
    void simpleAgent_usesChatModelSuppliedByHelperBean() {
        Instance<Object> lookup = lookup();
        bind(lookup, "modelHelpers", new ModelHelpers());

        AgentWithHelperModel agent = CommonAgentCreator.create(lookup, AgentWithHelperModel.class);

        assertEquals("from helper model", agent.process("hello"));
    }

    @Test
    void plannerAgent_acceptsPlannerSuppliedByHelperBean() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "plannerHelpers", new PlannerHelpers());

        assertNotNull(CommonAgentCreator.create(lookup, PlannerWithHelper.class));
        assertThrows(
                IllegalArgumentException.class, () -> CommonAgentCreator.create(lookup, PlannerWithoutPlanner.class));
    }

    @Test
    void decisionAgent_acceptsDecisionModelSuppliedByHelperBean() {
        Instance<Object> lookup = lookup();
        bind(lookup, "decisionHelpers", new DecisionHelpers());

        assertNotNull(CommonAgentCreator.create(lookup, DecisionWithHelperModel.class));
    }

    @Test
    void unresolvableHelper_isSkippedWithWarning() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());

        List<LogRecord> records = captureLogs(() -> {
            SequenceWithMissingHelper sequence = CommonAgentCreator.create(lookup, SequenceWithMissingHelper.class);
            sequence.count(0);
        });

        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING && r.getMessage().startsWith("Helper ")));
    }

    @Test
    void helpersOfAnAiServiceWithoutAgentMethod_areIgnoredWithWarning() {
        Instance<Object> lookup = lookup();
        bind(lookup, "modelHelpers", new ModelHelpers());
        Instance<ChatModel> chatModel = mock(Instance.class);
        when(chatModel.isResolvable()).thenReturn(true);
        when(chatModel.get()).thenReturn(mock(ChatModel.class));
        doReturn(chatModel).when(lookup).select(ChatModel.class);

        List<LogRecord> records =
                captureLogs(() -> assertNotNull(CommonAgentCreator.create(lookup, AiServiceWithHelpers.class)));

        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING && r.getMessage().startsWith("helperNames is ignored")));
    }

    private static List<LogRecord> captureLogs(Runnable action) {
        Logger logger = Logger.getLogger(CommonAgentCreator.class.getName());
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
        }
        return records;
    }
}
