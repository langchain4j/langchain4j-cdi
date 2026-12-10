package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.declarative.ActivationCondition;
import dev.langchain4j.agentic.internal.McpClientBuilder;
import dev.langchain4j.agentic.internal.McpService;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.agentic.supervisor.SupervisorAgentService;
import dev.langchain4j.cdi.spi.RegisterHumanInTheLoopAgent;
import dev.langchain4j.cdi.spi.RegisterMcpClientAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import java.time.Duration;
import java.util.function.Consumer;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Tests the activation conditions of agents used as sub-agents. */
class AgentActivationConditionTest {

    public static class Counter {

        @Agent(outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    public static class InnerHelpers {

        @ActivationCondition
        public boolean enabled(@V("enabled") boolean enabled) {
            return enabled;
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterHumanInTheLoopAgent(
            outputKey = "approval",
            activationConditionName = "needsApproval",
            activationConditionDescription = "the amount is large")
    public interface Approval {

        static String askUser(AgenticScope scope) {
            return "approved";
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"approval"},
            outputKey = "approval")
    interface PaymentFlow {

        String pay(@V("amount") int amount);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            outputKey = "count",
            helperNames = {"innerHelpers"})
    public interface InnerSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"inner"},
            outputKey = "count")
    interface OuterSequence {

        int count(@V("count") int count, @V("enabled") boolean enabled);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterMcpClientAgent(
            mcpClientName = "myMcpClient",
            mcpToolName = "web_search",
            resolutionTimeoutSeconds = 20,
            activationConditionName = "needsSearch",
            activationConditionDescription = "a search is needed")
    interface ConditionalMcpAgent {

        String search(@V("query") String query);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(activationConditionName = "isEnabled", activationConditionDescription = "writing is enabled")
    public interface AgentWriter {

        @Agent(outputKey = "text")
        @UserMessage("Write about {{topic}}")
        String write(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(outputKey = "text", activationConditionName = "isEnabled")
    public interface AiServiceWriter {

        @UserMessage("Write about {{topic}}")
        String write(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"writer"},
            outputKey = "text")
    interface Publication {

        String publish(@V("topic") String topic, @V("enabled") boolean enabled);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            outputKey = "count",
            activationConditionName = "isEnabled",
            activationConditionDescription = "counting is enabled")
    public interface ConditionalSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            outputKey = "count",
            helperNames = {"innerHelpers"},
            activationConditionName = "never")
    public interface OverriddenSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSupervisorAgent(
            subAgentNames = {},
            beforeCallName = "prepare",
            activationConditionName = "isEnabled",
            activationConditionDescription = "supervision is enabled")
    interface ConditionalSupervisor {

        String supervise(@V("request") String request);
    }

    private static final Predicate<AgenticScope> IS_ENABLED = scope -> (boolean) scope.readState("enabled");

    private static ChatModel fixedModel(String answer) {
        return new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(AiMessage.from(answer)).build();
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static void bindDefaultChatModel(Instance<Object> lookup, ChatModel model) {
        Instance<ChatModel> chatModel = mock(Instance.class);
        when(chatModel.isResolvable()).thenReturn(true);
        when(chatModel.get()).thenReturn(model);
        doReturn(chatModel).when(lookup).select(ChatModel.class);
    }

    @Test
    void simpleAgentWithAgentMethod_runsOnlyWhenItsConditionIsTrue() {
        Instance<Object> lookup = lookup();
        bindDefaultChatModel(lookup, fixedModel("written"));
        bind(lookup, "isEnabled", IS_ENABLED);
        bind(lookup, "writer", CommonAgentCreator.create(lookup, AgentWriter.class));

        Publication publication = CommonAgentCreator.create(lookup, Publication.class);

        assertEquals("written", publication.publish("cdi", true));
        assertNull(publication.publish("cdi", false));
    }

    @Test
    void simpleAgentWithoutAgentMethod_runsOnlyWhenItsConditionIsTrue() {
        Instance<Object> lookup = lookup();
        bindDefaultChatModel(lookup, fixedModel("written"));
        bind(lookup, "isEnabled", IS_ENABLED);
        bind(lookup, "writer", CommonAgentCreator.create(lookup, AiServiceWriter.class));

        Publication publication = CommonAgentCreator.create(lookup, Publication.class);

        assertEquals("written", publication.publish("cdi", true));
        assertNull(publication.publish("cdi", false));
    }

    @Test
    void conditionOfAComposedAgentAnnotation_isKeptWhenItIsUsedAsSubAgent() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "isEnabled", IS_ENABLED);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, ConditionalSequence.class));

        OuterSequence outer = CommonAgentCreator.create(lookup, OuterSequence.class);

        assertEquals(1, outer.count(0, true));
        assertEquals(0, outer.count(0, false));
    }

    @Test
    void conditionOfTheAnnotation_takesPrecedenceOverTheConditionOfAHelper() {
        Instance<Object> lookup = lookup();
        Predicate<AgenticScope> never = scope -> false;
        bind(lookup, "counter", new Counter());
        bind(lookup, "innerHelpers", new InnerHelpers());
        bind(lookup, "never", never);
        bind(lookup, "inner", CommonAgentCreator.create(lookup, OverriddenSequence.class));

        OuterSequence outer = CommonAgentCreator.create(lookup, OuterSequence.class);

        assertEquals(0, outer.count(0, true));
    }

    @Test
    @SuppressWarnings("unchecked")
    void supervisorAgent_passesItsBeforeCallAndConditionToTheBuilder() {
        Instance<Object> lookup = lookup();
        Consumer<AgenticScope> prepare = scope -> {};
        bind(lookup, "prepare", prepare);
        bind(lookup, "isEnabled", IS_ENABLED);

        SupervisorAgentService<ConditionalSupervisor> supervisorBuilder = mock(SupervisorAgentService.class);
        when(supervisorBuilder.build()).thenReturn(mock(ConditionalSupervisor.class));

        try (MockedStatic<AgenticServices> services = mockStatic(AgenticServices.class, CALLS_REAL_METHODS)) {
            services.when(() -> AgenticServices.supervisorBuilder(ConditionalSupervisor.class))
                    .thenReturn(supervisorBuilder);

            CommonAgentCreator.create(lookup, ConditionalSupervisor.class);

            verify(supervisorBuilder).beforeCall(prepare);
            verify(supervisorBuilder).activationCondition("supervision is enabled", IS_ENABLED);
        }
    }

    @Test
    void humanInTheLoopSubAgent_runsOnlyWhenItsConditionIsTrue() {
        Instance<Object> lookup = lookup();
        Predicate<AgenticScope> needsApproval = scope -> (int) scope.readState("amount") > 100;
        bind(lookup, "needsApproval", needsApproval);
        bind(lookup, "approval", CommonAgentCreator.create(lookup, Approval.class));

        PaymentFlow flow = CommonAgentCreator.create(lookup, PaymentFlow.class);

        assertEquals("approved", flow.pay(500));
        assertNull(flow.pay(5));
    }

    @Test
    void conditionOfAnAgentBean_isKeptWhenItIsUsedAsSubAgent() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "innerHelpers", new InnerHelpers());
        bind(lookup, "inner", CommonAgentCreator.create(lookup, InnerSequence.class));

        OuterSequence outer = CommonAgentCreator.create(lookup, OuterSequence.class);

        assertEquals(1, outer.count(0, true));
        assertEquals(0, outer.count(0, false));
    }

    @Test
    @SuppressWarnings("unchecked")
    void mcpClientAgent_passesItsConditionAndResolutionTimeoutToTheBuilder() {
        Instance<Object> lookup = lookup();
        Predicate<AgenticScope> needsSearch = scope -> true;
        bind(lookup, "needsSearch", needsSearch);
        bind(lookup, "myMcpClient", new Object());

        McpClientBuilder<ConditionalMcpAgent> mcpBuilder = mock(McpClientBuilder.class);
        when(mcpBuilder.toolName(anyString())).thenReturn(mcpBuilder);
        when(mcpBuilder.async(anyBoolean())).thenReturn(mcpBuilder);
        when(mcpBuilder.build()).thenReturn(mock(ConditionalMcpAgent.class));
        McpService mcpService = mock(McpService.class);
        when(mcpService.mcpBuilder(any(), eq(Object.class), eq(ConditionalMcpAgent.class)))
                .thenReturn(mcpBuilder);

        try (MockedStatic<McpService> mcpStatic = mockStatic(McpService.class)) {
            mcpStatic.when(McpService::get).thenReturn(mcpService);

            CommonAgentCreator.create(lookup, ConditionalMcpAgent.class);

            verify(mcpBuilder).activationCondition("a search is needed", needsSearch);
            verify(mcpBuilder).resolutionTimeout(Duration.ofSeconds(20));
        }
    }
}
