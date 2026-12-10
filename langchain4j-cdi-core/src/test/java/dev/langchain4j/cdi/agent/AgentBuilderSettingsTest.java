package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.agent.DecisionAgentBuilder;
import dev.langchain4j.agentic.observability.AgentListener;
import dev.langchain4j.agentic.observability.AgentRequest;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.agentic.scope.AgenticScopeAccess;
import dev.langchain4j.agentic.supervisor.SupervisorAgentService;
import dev.langchain4j.agentic.supervisor.SupervisorAgentServiceImpl;
import dev.langchain4j.agentic.workflow.ParallelMapperService;
import dev.langchain4j.cdi.aiservice.CdiLookupHelper;
import dev.langchain4j.cdi.spi.RegisterDecisionAgent;
import dev.langchain4j.cdi.spi.RegisterParallelAgent;
import dev.langchain4j.cdi.spi.RegisterParallelMapperAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import dev.langchain4j.guardrail.config.OutputGuardrailsConfig;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.decision.DecisionModel;
import dev.langchain4j.model.decision.request.DecisionRequestParameters;
import dev.langchain4j.service.V;
import dev.langchain4j.service.tool.ToolExecutor;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.ToolProviderResult;
import dev.langchain4j.service.tool.search.simple.SimpleToolSearchStrategy;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** Tests the builder settings that the agent annotations name as CDI beans. */
class AgentBuilderSettingsTest {

    // --- Simple agents: each setting on an @Agent method and on a plain AI service ---

    interface Assistant {

        String answer(String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(systemMessageTransformerName = "shout")
    public interface TransformingAgent extends Assistant {

        @Agent
        @dev.langchain4j.service.SystemMessage("be brief")
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(systemMessageTransformerName = "shout")
    public interface TransformingAiService extends Assistant {

        @dev.langchain4j.service.SystemMessage("be brief")
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolProviderName = "firstTools",
            toolProviderNames = {"secondTools"})
    public interface ProvidedToolsAgent extends Assistant {

        @Agent
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolProviderName = "firstTools",
            toolProviderNames = {"secondTools"})
    public interface ProvidedToolsAiService extends Assistant {

        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            hallucinatedToolNameStrategyName = "unknownTool")
    public interface HallucinationAgent extends Assistant {

        @Agent
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            hallucinatedToolNameStrategyName = "unknownTool")
    public interface HallucinationAiService extends Assistant {

        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            toolSearchStrategyName = "toolSearch")
    public interface SearchingAgent extends Assistant {

        @Agent
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            toolNames = {"ping"},
            toolSearchStrategyName = "toolSearch")
    public interface SearchingAiService extends Assistant {

        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            outputGuardrails = {AlwaysRetry.class},
            outputGuardrailsConfigName = "fourAttempts")
    public interface GuardedAgent extends Assistant {

        @Agent
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(
            outputGuardrails = {AlwaysRetry.class},
            outputGuardrailsConfigName = "fourAttempts")
    public interface GuardedAiService extends Assistant {

        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(contextName = "scopeContext")
    public interface ContextAgent extends Assistant {

        @Agent(outputKey = "answer")
        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"contextual"},
            outputKey = "answer")
    public interface ContextualSequence {

        String ask(@V("question") String question);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(contextName = "scopeContext")
    public interface ContextAiService extends Assistant {

        @dev.langchain4j.service.UserMessage("{{question}}")
        String answer(@V("question") String question);
    }

    public static class Ping {

        @Tool("Pings")
        public String ping() {
            return "pong";
        }
    }

    public static class AlwaysRetry implements OutputGuardrail {

        @Override
        public OutputGuardrailResult validate(AiMessage responseFromLLM) {
            return retry("try again");
        }
    }

    @Test
    void agentMethod_transformsTheSystemMessage() {
        assertTransformsTheSystemMessage(TransformingAgent.class);
    }

    @Test
    void aiService_transformsTheSystemMessage() {
        assertTransformsTheSystemMessage(TransformingAiService.class);
    }

    @Test
    void systemMessageTransformer_canReadTheInvocationContext() {
        Instance<Object> lookup = lookup();
        BiFunction<String, InvocationContext, String> withContext =
                (message, context) -> message + (context != null ? " [context]" : "");
        bind(lookup, "shout", withContext);
        bindDefaultChatModel(lookup, AgentBuilderSettingsTest::systemMessageOf);

        assertEquals(
                "be brief [context]",
                CommonAgentCreator.create(lookup, TransformingAgent.class).answer("hi"));
    }

    @Test
    void agentMethod_usesEveryNamedToolProvider() {
        assertUsesEveryNamedToolProvider(ProvidedToolsAgent.class);
    }

    @Test
    void aiService_usesEveryNamedToolProvider() {
        assertUsesEveryNamedToolProvider(ProvidedToolsAiService.class);
    }

    @Test
    void agentMethod_usesTheHallucinatedToolNameStrategy() {
        assertUsesTheHallucinatedToolNameStrategy(HallucinationAgent.class);
    }

    @Test
    void aiService_usesTheHallucinatedToolNameStrategy() {
        assertUsesTheHallucinatedToolNameStrategy(HallucinationAiService.class);
    }

    @Test
    void agentMethod_offersOnlyTheToolSearchToolsFirst() {
        assertOffersOnlyTheToolSearchToolsFirst(SearchingAgent.class);
    }

    @Test
    void aiService_offersOnlyTheToolSearchToolsFirst() {
        assertOffersOnlyTheToolSearchToolsFirst(SearchingAiService.class);
    }

    @Test
    void agentMethod_retriesAsTheOutputGuardrailsConfigSays() {
        assertRetriesAsTheOutputGuardrailsConfigSays(GuardedAgent.class);
    }

    @Test
    void aiService_retriesAsTheOutputGuardrailsConfigSays() {
        assertRetriesAsTheOutputGuardrailsConfigSays(GuardedAiService.class);
    }

    @Test
    void agentMethod_addsTheContextOfTheAgenticScopeToThePrompt() {
        Instance<Object> lookup = lookup();
        Function<AgenticScope, String> scopeContext = scope -> "the user is a pilot";
        bind(lookup, "scopeContext", scopeContext);
        bindDefaultChatModel(lookup, AgentBuilderSettingsTest::userMessageOf);
        bind(lookup, "contextual", CommonAgentCreator.create(lookup, ContextAgent.class));

        String prompt =
                CommonAgentCreator.create(lookup, ContextualSequence.class).ask("hi");

        assertTrue(prompt.contains("the user is a pilot"), prompt);
    }

    @Test
    void aiService_warnsThatTheContextIsIgnored() {
        Instance<Object> lookup = lookup();
        bindDefaultChatModel(lookup, AgentBuilderSettingsTest::userMessageOf);

        List<LogRecord> records =
                captureLogs(CommonAgentCreator.class, () -> CommonAgentCreator.create(lookup, ContextAiService.class));

        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING && r.getMessage().startsWith("contextName is ignored")));
    }

    private static void assertTransformsTheSystemMessage(Class<? extends Assistant> agentClass) {
        Instance<Object> lookup = lookup();
        UnaryOperator<String> shout = message -> message.toUpperCase() + "!";
        bind(lookup, "shout", shout);
        bindDefaultChatModel(lookup, AgentBuilderSettingsTest::systemMessageOf);

        assertEquals("BE BRIEF!", CommonAgentCreator.create(lookup, agentClass).answer("hi"));
    }

    private static void assertUsesEveryNamedToolProvider(Class<? extends Assistant> agentClass) {
        Instance<Object> lookup = lookup();
        List<String> executed = new CopyOnWriteArrayList<>();
        bind(lookup, "secondTools", Object.class, toolProvider("second", executed));
        doReturn(TestLookupInstances.resolvable(toolProvider("first", executed)))
                .when(lookup)
                .select(ToolProvider.class, jakarta.enterprise.inject.literal.NamedLiteral.of("firstTools"));
        bindDefaultChatModel(
                lookup,
                request -> request.messages().size() == 1
                        ? AiMessage.from(toolRequest("1", "first"), toolRequest("2", "second"))
                        : AiMessage.from("done"));

        assertEquals("done", CommonAgentCreator.create(lookup, agentClass).answer("hi"));
        assertEquals(List.of("first", "second"), executed.stream().sorted().toList());
    }

    private static void assertUsesTheHallucinatedToolNameStrategy(Class<? extends Assistant> agentClass) {
        Instance<Object> lookup = lookup();
        List<String> unknownTools = new CopyOnWriteArrayList<>();
        Function<ToolExecutionRequest, ToolExecutionResultMessage> unknownTool = request -> {
            unknownTools.add(request.name());
            return ToolExecutionResultMessage.from(request, "there is no such tool");
        };
        bind(lookup, "ping", new Ping());
        bind(lookup, "unknownTool", unknownTool);
        bindDefaultChatModel(
                lookup,
                request -> request.messages().size() == 1
                        ? AiMessage.from(toolRequest("1", "teleport"))
                        : AiMessage.from("done"));

        assertEquals("done", CommonAgentCreator.create(lookup, agentClass).answer("hi"));
        assertEquals(List.of("teleport"), unknownTools);
    }

    private static void assertOffersOnlyTheToolSearchToolsFirst(Class<? extends Assistant> agentClass) {
        Instance<Object> lookup = lookup();
        List<List<String>> offeredTools = new CopyOnWriteArrayList<>();
        bind(lookup, "ping", new Ping());
        bind(lookup, "toolSearch", new SimpleToolSearchStrategy());
        bindDefaultChatModel(lookup, request -> {
            offeredTools.add(request.toolSpecifications().stream()
                    .map(ToolSpecification::name)
                    .toList());
            return AiMessage.from("done");
        });

        assertEquals("done", CommonAgentCreator.create(lookup, agentClass).answer("hi"));
        assertFalse(offeredTools.get(0).isEmpty());
        assertFalse(offeredTools.get(0).contains("ping"), offeredTools.toString());
    }

    private static void assertRetriesAsTheOutputGuardrailsConfigSays(Class<? extends Assistant> agentClass) {
        Instance<Object> lookup = lookup();
        AtomicInteger calls = new AtomicInteger();
        bind(
                lookup,
                "fourAttempts",
                OutputGuardrailsConfig.builder().maxRetries(4).build());
        bindDefaultChatModel(lookup, request -> {
            calls.incrementAndGet();
            return AiMessage.from("rejected");
        });
        Assistant agent = CommonAgentCreator.create(lookup, agentClass);

        assertThrows(RuntimeException.class, () -> agent.answer("hi"));
        assertEquals(4, calls.get());
    }

    // --- Composed agents ---

    public static class Counter {

        @Agent(outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    public static class Doubler {

        @Agent(outputKey = "double")
        public int twice(@V("n") int n) {
            return 2 * n;
        }
    }

    public static class Tripler {

        @Agent(outputKey = "triple")
        public int thrice(@V("n") int n) {
            return 3 * n;
        }
    }

    public static class RecordingExecutor implements Executor {

        final AtomicInteger executions = new AtomicInteger();

        @Override
        public void execute(Runnable command) {
            executions.incrementAndGet();
            command.run();
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            outputKey = "count",
            defaultMemoryIdSupplierName = "currentUser")
    public interface RememberingSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelAgent(
            subAgentNames = {"doubler", "tripler"},
            outputKey = "double",
            executorName = "subAgentExecutor")
    public interface Fanout {

        int run(@V("n") int n);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelAgent(
            subAgentNames = {"doubler"},
            outputKey = "double",
            executorName = "missingExecutor")
    public interface FanoutWithMissingExecutor {

        int run(@V("n") int n);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSupervisorAgent(
            subAgentNames = {},
            requestGeneratorName = "request")
    interface GeneratingSupervisor {

        String supervise(@V("request") String request);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            name = "counting",
            subAgentNames = {"counter"},
            outputKey = "count",
            agentListenerName = "recorder")
    public interface ListenedSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterParallelMapperAgent(
            itemsKey = "items",
            subAgentNames = {},
            executorName = "mapperExecutor")
    interface MappingFanout {

        List<Object> map(@V("items") List<String> items);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            outputKey = "count",
            activationConditionName = "notAPredicate")
    public interface WronglyConditionedSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSupervisorAgent(
            subAgentNames = {},
            defaultMemoryIdSupplierName = "currentUser")
    interface RememberingSupervisor {

        String supervise(@V("request") String request);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterDecisionAgent(requestParametersName = "decisionParameters")
    interface Judge {

        boolean isUrgent(@V("text") String text);
    }

    @Test
    void composedAgent_notifiesItsListener() {
        Instance<Object> lookup = lookup();
        List<String> events = new CopyOnWriteArrayList<>();
        AgentListener recorder = new AgentListener() {
            @Override
            public void beforeAgentInvocation(AgentRequest request) {
                events.add("before " + request.agentName());
            }
        };
        bind(lookup, "counter", new Counter());
        doReturn(TestLookupInstances.resolvable(recorder))
                .when(lookup)
                .select(AgentListener.class, NamedLiteral.of("recorder"));

        assertEquals(
                1, CommonAgentCreator.create(lookup, ListenedSequence.class).count(0));
        assertTrue(events.contains("before counting"), events.toString());
    }

    @Test
    void composedAgent_keepsItsScopeUnderTheSuppliedMemoryId() {
        Instance<Object> lookup = lookup();
        Supplier<Object> currentUser = () -> "user-1";
        bind(lookup, "counter", new Counter());
        bind(lookup, "currentUser", currentUser);
        RememberingSequence sequence = CommonAgentCreator.create(lookup, RememberingSequence.class);

        assertEquals(1, sequence.count(0));

        AgenticScope scope = ((AgenticScopeAccess) sequence).getAgenticScope("user-1");
        assertNotNull(scope);
        assertEquals(1, scope.readState("count"));
    }

    @Test
    void parallelAgent_runsItsSubAgentsOnTheNamedExecutor() {
        Instance<Object> lookup = lookup();
        RecordingExecutor executor = new RecordingExecutor();
        bind(lookup, "doubler", new Doubler());
        bind(lookup, "tripler", new Tripler());
        bind(lookup, "subAgentExecutor", executor);

        assertEquals(4, CommonAgentCreator.create(lookup, Fanout.class).run(2));
        assertEquals(2, executor.executions.get());
    }

    @Test
    void unresolvableBeanName_isLoggedAndIgnored() {
        Instance<Object> lookup = lookup();
        bind(lookup, "doubler", new Doubler());

        List<LogRecord> records = captureLogs(
                CdiLookupHelper.class,
                () -> assertEquals(
                        4,
                        CommonAgentCreator.create(lookup, FanoutWithMissingExecutor.class)
                                .run(2)));

        assertTrue(records.stream()
                .anyMatch(r -> r.getLevel() == Level.WARNING
                        && r.getMessage().contains("is not resolvable")
                        && List.of(r.getParameters()).contains("missingExecutor")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void supervisorAgent_passesItsRequestGeneratorToTheBuilder() {
        Instance<Object> lookup = lookup();
        Function<AgenticScope, String> request = scope -> "plan the trip";
        bind(lookup, "request", request);
        SupervisorAgentService<GeneratingSupervisor> supervisorBuilder = mock(SupervisorAgentService.class);
        when(supervisorBuilder.build()).thenReturn(mock(GeneratingSupervisor.class));

        try (MockedStatic<AgenticServices> services = mockStatic(AgenticServices.class, CALLS_REAL_METHODS)) {
            services.when(() -> AgenticServices.supervisorBuilder(GeneratingSupervisor.class))
                    .thenReturn(supervisorBuilder);

            CommonAgentCreator.create(lookup, GeneratingSupervisor.class);

            verify(supervisorBuilder).requestGenerator(request);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void supervisorAgent_setsTheDefaultMemoryIdSupplierOnItsBuilder() {
        Instance<Object> lookup = lookup();
        Supplier<Object> currentUser = () -> "user-1";
        bind(lookup, "currentUser", currentUser);
        // the real builder, an AbstractServiceBuilder, whose build() needs a chat model
        SupervisorAgentServiceImpl<RememberingSupervisor> supervisorBuilder =
                spy((SupervisorAgentServiceImpl<RememberingSupervisor>)
                        AgenticServices.supervisorBuilder(RememberingSupervisor.class));
        doReturn(mock(RememberingSupervisor.class)).when(supervisorBuilder).build();

        try (MockedStatic<AgenticServices> services = mockStatic(AgenticServices.class, CALLS_REAL_METHODS)) {
            services.when(() -> AgenticServices.supervisorBuilder(RememberingSupervisor.class))
                    .thenReturn(supervisorBuilder);

            CommonAgentCreator.create(lookup, RememberingSupervisor.class);

            verify(supervisorBuilder).defaultMemoryIdSupplier(currentUser);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void parallelMapperAgent_passesItsExecutorToTheBuilder() {
        Instance<Object> lookup = lookup();
        Executor executor = Runnable::run;
        bind(lookup, "mapperExecutor", executor);
        ParallelMapperService<MappingFanout> mapperBuilder = mock(ParallelMapperService.class, RETURNS_SELF);
        when(mapperBuilder.build()).thenReturn(mock(MappingFanout.class));

        try (MockedStatic<AgenticServices> services = mockStatic(AgenticServices.class, CALLS_REAL_METHODS)) {
            services.when(() -> AgenticServices.parallelMapperBuilder(MappingFanout.class))
                    .thenReturn(mapperBuilder);

            CommonAgentCreator.create(lookup, MappingFanout.class);

            verify(mapperBuilder).executor(executor);
        }
    }

    @Test
    void activationCondition_ofTheWrongType_isLoggedWithItsType() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());
        bind(lookup, "notAPredicate", "not a predicate");

        List<LogRecord> records = captureLogs(
                CdiLookupHelper.class, () -> CommonAgentCreator.create(lookup, WronglyConditionedSequence.class));

        assertTrue(
                records.stream()
                        .anyMatch(r -> r.getLevel() == Level.WARNING
                                && List.of(r.getParameters()).contains("activationConditionName")
                                && List.of(r.getParameters()).contains(String.class.getName())),
                records.toString());
    }

    @Test
    @SuppressWarnings("unchecked")
    void defaultMemoryIdSupplier_isLoggedAndIgnoredWhenTheBuilderCannotTakeIt() {
        Instance<Object> lookup = lookup();
        Supplier<Object> currentUser = () -> "user-1";
        bind(lookup, "currentUser", currentUser);
        // a builder that is not an AbstractServiceBuilder
        SupervisorAgentService<RememberingSupervisor> supervisorBuilder = mock(SupervisorAgentService.class);
        when(supervisorBuilder.build()).thenReturn(mock(RememberingSupervisor.class));

        try (MockedStatic<AgenticServices> services = mockStatic(AgenticServices.class, CALLS_REAL_METHODS)) {
            services.when(() -> AgenticServices.supervisorBuilder(RememberingSupervisor.class))
                    .thenReturn(supervisorBuilder);

            List<LogRecord> records = captureLogs(
                    CommonAgentCreator.class, () -> CommonAgentCreator.create(lookup, RememberingSupervisor.class));

            assertTrue(records.stream()
                    .anyMatch(r -> r.getLevel() == Level.WARNING
                            && r.getMessage().startsWith("defaultMemoryIdSupplierName is ignored")));
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void decisionAgent_passesItsRequestParametersToTheBuilder() {
        Instance<Object> lookup = lookup();
        DecisionRequestParameters parameters =
                DecisionRequestParameters.builder().modelName("judge-v2").build();
        bind(lookup, "decisionParameters", parameters);
        doReturn(TestLookupInstances.resolvable(mock(DecisionModel.class)))
                .when(lookup)
                .select(DecisionModel.class);
        DecisionAgentBuilder<Judge> decisionBuilder = mock(DecisionAgentBuilder.class, RETURNS_SELF);

        try (MockedStatic<AgenticServices> services = mockStatic(AgenticServices.class, CALLS_REAL_METHODS)) {
            services.when(() -> AgenticServices.decisionAgentBuilder(Judge.class))
                    .thenReturn(decisionBuilder);

            CommonAgentCreator.create(lookup, Judge.class);

            verify(decisionBuilder).requestParameters(parameters);
        }
    }

    // --- Helpers ---

    private static AiMessage systemMessageOf(ChatRequest request) {
        return AiMessage.from(request.messages().stream()
                .filter(SystemMessage.class::isInstance)
                .map(message -> ((SystemMessage) message).text())
                .findFirst()
                .orElse("no system message"));
    }

    private static AiMessage userMessageOf(ChatRequest request) {
        List<ChatMessage> messages = request.messages();
        return AiMessage.from(((UserMessage) messages.get(messages.size() - 1)).singleText());
    }

    private static ToolExecutionRequest toolRequest(String id, String name) {
        return ToolExecutionRequest.builder().id(id).name(name).arguments("{}").build();
    }

    private static ToolProvider toolProvider(String toolName, List<String> executed) {
        ToolSpecification specification =
                ToolSpecification.builder().name(toolName).description(toolName).build();
        ToolExecutor executor = (request, memoryId) -> {
            executed.add(toolName);
            return "ok";
        };
        return request -> new ToolProviderResult(Map.of(specification, executor));
    }

    @SuppressWarnings("unchecked")
    private static void bindDefaultChatModel(Instance<Object> lookup, Function<ChatRequest, AiMessage> answers) {
        ChatModel model = new ChatModel() {
            @Override
            public ChatResponse doChat(ChatRequest request) {
                return ChatResponse.builder().aiMessage(answers.apply(request)).build();
            }
        };
        doReturn(TestLookupInstances.resolvable(model)).when(lookup).select(ChatModel.class);
    }

    private static List<LogRecord> captureLogs(Class<?> loggingClass, Runnable action) {
        Logger logger = Logger.getLogger(loggingClass.getName());
        List<LogRecord> records = new CopyOnWriteArrayList<>();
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

    /** Resolvable {@link Instance} mocks for the lookups made by type. */
    private static final class TestLookupInstances {

        @SuppressWarnings("unchecked")
        static <T> Instance<T> resolvable(T bean) {
            Instance<T> instance = mock(Instance.class);
            when(instance.isResolvable()).thenReturn(true);
            when(instance.get()).thenReturn(bean);
            return instance;
        }
    }
}
