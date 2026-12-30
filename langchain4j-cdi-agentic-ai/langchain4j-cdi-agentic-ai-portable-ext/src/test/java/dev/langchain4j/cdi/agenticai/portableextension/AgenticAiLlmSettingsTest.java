package dev.langchain4j.cdi.agenticai.portableextension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.cdi.agenticai.LlmSettings;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.InputGuardrailResult;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrailResult;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrailRequest;
import dev.langchain4j.guardrail.ToolInputGuardrailResult;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.rag.DefaultRetrievalAugmentor;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.Content;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.query.Query;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LLMException;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.spi.DeploymentException;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Qualifier;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Agents whose {@code LargeLanguageModel} has tools, retrieval, guardrails and a model of its own:
 * {@code @LlmSettings}.
 */
class AgenticAiLlmSettingsTest {

    /**
     * A model that does as the last prompt says: {@code [tool:name argument]} asks for a tool, {@code [history]} gives
     * the earlier prompts, {@code [system]} the system message; anything else is echoed. A tool result is answered with
     * {@code tool said: ...}, or with a failure when the prompt had {@code [then fail]}.
     */
    static class ScriptedModel implements ChatModel {
        private final String name;
        final List<ChatRequest> requests = Collections.synchronizedList(new ArrayList<>());

        ScriptedModel(String name) {
            this.name = name;
        }

        List<ChatRequest> requests() {
            return List.copyOf(requests);
        }

        @Override
        public ChatResponse doChat(ChatRequest request) {
            requests.add(request);
            List<ChatMessage> messages = request.messages();
            ChatMessage last = messages.get(messages.size() - 1);
            if (last instanceof ToolExecutionResultMessage result) {
                boolean fails = messages.stream()
                        .filter(UserMessage.class::isInstance)
                        .anyMatch(
                                message -> ((UserMessage) message).singleText().contains("[then fail]"));
                if (fails) {
                    throw new IllegalStateException("the model went down after the tool");
                }
                return answer("tool said: " + result.text());
            }
            String prompt = ((UserMessage) last).singleText();
            if (prompt.contains("[tool:")) {
                String[] call = prompt.substring(prompt.indexOf("[tool:") + 6, prompt.indexOf(']'))
                        .split(" ", 2);
                // The one parameter of the tool, under the name the tool was declared to the model with
                String parameter = request.toolSpecifications().stream()
                        .filter(tool -> tool.name().equals(call[0]))
                        .flatMap(tool -> tool.parameters().properties().keySet().stream())
                        .findFirst()
                        .orElseThrow(() -> new IllegalStateException("The model was not given the tool " + call[0]));
                return ChatResponse.builder()
                        .aiMessage(AiMessage.from(ToolExecutionRequest.builder()
                                .id("call-" + requests.size())
                                .name(call[0])
                                .arguments("{\"" + parameter + "\":\"" + call[1] + "\"}")
                                .build()))
                        .build();
            }
            if (prompt.contains("[history]")) {
                return answer(messages.subList(0, messages.size() - 1).stream()
                        .filter(UserMessage.class::isInstance)
                        .map(message -> ((UserMessage) message).singleText())
                        .collect(Collectors.joining(" | ")));
            }
            if (prompt.contains("[system]")) {
                return answer(messages.stream()
                        .filter(SystemMessage.class::isInstance)
                        .map(message -> ((SystemMessage) message).text())
                        .collect(Collectors.joining(" | ")));
            }
            return answer(name + ": " + prompt);
        }

        private static ChatResponse answer(String text) {
            return ChatResponse.builder().aiMessage(AiMessage.from(text)).build();
        }
    }

    @ApplicationScoped
    static class DefaultModel extends ScriptedModel {
        DefaultModel() {
            super("default");
        }
    }

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @interface Precise {}

    /** Has a qualifier, so that the application still has one default chat model. */
    @ApplicationScoped
    @Precise
    @Named("precise")
    static class PreciseModel extends ScriptedModel {
        PreciseModel() {
            super("precise");
        }
    }

    @ApplicationScoped
    static class Trace {
        private final List<String> entries = Collections.synchronizedList(new ArrayList<>());

        void add(String entry) {
            entries.add(entry);
        }

        List<String> entries() {
            return List.copyOf(entries);
        }
    }

    /** A tool that is a bean. */
    @ApplicationScoped
    public static class CustomerHistory {
        @Inject
        Trace trace;

        @Tool("The orders of a customer")
        public String orders(@P("The name of the customer") String customer) {
            trace.add("tool called for " + customer);
            return customer + " has 2 orders";
        }
    }

    /** A tool that asks the model itself, while the model waits for it. */
    @ApplicationScoped
    @Named("summaries")
    public static class Summaries {
        @Inject
        LargeLanguageModel llm;

        @Tool("Summarises a text")
        public String summarise(@P("The text") String text) {
            return "summary by " + llm.query("summarise " + text);
        }
    }

    @ApplicationScoped
    @Named("policies")
    static class Policies implements ContentRetriever {
        @Override
        public List<Content> retrieve(Query query) {
            return List.of(Content.from("POLICY: no refund after 30 days"));
        }
    }

    @ApplicationScoped
    public static class NoSecrets implements InputGuardrail {
        @Override
        public InputGuardrailResult validate(UserMessage userMessage) {
            return userMessage.singleText().contains("secret") ? fatal("The prompt holds a secret") : success();
        }
    }

    /** Rewrites what it is to hide, and lets the prompt through. */
    @ApplicationScoped
    public static class Redaction implements InputGuardrail {
        @Override
        public InputGuardrailResult validate(UserMessage userMessage) {
            String text = userMessage.singleText();
            return text.contains("ssn 123") ? successWith(text.replace("ssn 123", "ssn XXX")) : success();
        }
    }

    @ApplicationScoped
    public static class NothingForbidden implements OutputGuardrail {
        @Override
        public OutputGuardrailResult validate(AiMessage answer) {
            return answer.text().contains("forbidden") ? fatal("The answer is forbidden") : success();
        }
    }

    record Ask(String text) {}

    record Lookup(String text) {}

    record Careful(String text) {}

    record Outer(String text) {}

    record PlainAsk(String text) {}

    @Agent
    @LlmSettings(
            chatModelName = "precise",
            systemMessage = "You are terse.",
            tools = CustomerHistory.class,
            toolNames = "summaries",
            inputGuardrails = NoSecrets.class)
    static class EquippedAgent {
        @Inject
        Trace trace;

        @Trigger
        void onAsk(@Observes Ask ask, LargeLanguageModel llm) {
            trace.add(llm.query(ask.text()));
        }

        @Action
        void recall(LargeLanguageModel llm) {
            trace.add("system: " + llm.query("[system]"));
        }

        @Outcome
        void finish(LargeLanguageModel llm) {
            trace.add("history: " + llm.query("[history]"));
        }

        @OnException
        void refused(LLMException e) {
            trace.add("refused: " + rootMessage(e));
        }

        private static String rootMessage(Throwable e) {
            Throwable root = e;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            return root.getMessage();
        }
    }

    /** Retrieval, and nothing else. */
    @Agent
    @LlmSettings(contentRetrieverName = "policies")
    static class RetrievingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onLookup(@Observes Lookup lookup, LargeLanguageModel llm) {
            trace.add(llm.query(lookup.text()));
            trace.add("history: " + llm.query("[history]"));
        }
    }

    /** Guardrails that rewrite the prompt and check the answer. */
    @Agent
    @LlmSettings(inputGuardrails = Redaction.class, outputGuardrails = NothingForbidden.class)
    static class CarefulAgent {
        @Inject
        Trace trace;

        @Trigger
        void onCareful(@Observes Careful careful, LargeLanguageModel llm) {
            trace.add(llm.query(careful.text()));
        }

        @Outcome
        void finish(LargeLanguageModel llm) {
            trace.add("history: " + llm.query("[history]"));
        }

        @OnException
        void refused(LLMException e) {
            trace.add("refused");
        }
    }

    /** Has the settings of its superclass. */
    @LlmSettings(chatModelName = "precise", systemMessage = "You delegate.")
    abstract static class PreciseBase {}

    @Agent
    static class DelegatingAgent extends PreciseBase {
        @Inject
        Trace trace;

        @Inject
        Event<PlainAsk> plain;

        @Trigger
        void onOuter(@Observes Outer outer, LargeLanguageModel llm) {
            trace.add(llm.query(outer.text()));
        }

        @Action
        void delegate() {
            // The workflow of an agent without settings, inside this one
            plain.fire(new PlainAsk("inner"));
        }

        @Outcome
        void finish(LargeLanguageModel llm) {
            trace.add("outer system: " + llm.query("[system]"));
            trace.add("outer history: " + llm.query("[history]"));
        }
    }

    /** No settings: the default model, alone. */
    @Agent
    static class PlainAgent {
        @Inject
        Trace trace;

        @Trigger
        void onAsk(@Observes PlainAsk ask, LargeLanguageModel llm) {
            trace.add(llm.query(ask.text()));
            trace.add("system: [" + llm.query("[system]") + "]");
        }
    }

    private WeldContainer container;

    private void start(Class<?>... beanClasses) {
        container = new Weld()
                .disableDiscovery()
                .addExtension(new AgenticAiPortableExtension())
                .addBeanClasses(
                        Trace.class,
                        DefaultModel.class,
                        PreciseModel.class,
                        CustomerHistory.class,
                        Summaries.class,
                        Policies.class,
                        NoSecrets.class,
                        Redaction.class,
                        NothingForbidden.class)
                .addBeanClasses(beanClasses)
                .initialize();
    }

    @AfterEach
    void stop() {
        if (container != null) {
            container.close();
        }
    }

    private List<String> trace() {
        return container.select(Trace.class).get().entries();
    }

    private void fire(Object event) {
        container.getBeanManager().getEvent().fire(event);
    }

    private ScriptedModel preciseModel() {
        return container
                .select(PreciseModel.class, new Precise() {
                    @Override
                    public Class<Precise> annotationType() {
                        return Precise.class;
                    }
                })
                .get();
    }

    @Test
    void theModelOfAnAgentCallsItsTools() {
        start(EquippedAgent.class);

        fire(new Ask("[tool:orders bob]"));

        assertThat(trace())
                .containsExactly(
                        "tool called for bob",
                        "tool said: bob has 2 orders",
                        "system: You are terse.",
                        "history: [tool:orders bob] | [system]");
    }

    @Test
    void anAgentHasItsOwnChatModelAndSystemMessageAndAnotherAgentDoesNot() {
        start(EquippedAgent.class, PlainAgent.class);

        fire(new Ask("hello"));
        fire(new PlainAsk("hello"));

        assertThat(trace())
                .containsExactly(
                        "precise: hello",
                        "system: You are terse.",
                        "history: hello | [system]",
                        "default: hello",
                        "system: []");
    }

    @Test
    void agentsWithDifferentSettingsRunInsideOneAnother() {
        start(DelegatingAgent.class, PlainAgent.class);

        fire(new Outer("outer"));

        // The settings come from the superclass of the agent; the inner workflow has none, and its own conversation
        assertThat(trace())
                .containsExactly(
                        "precise: outer",
                        "default: inner",
                        "system: []",
                        "outer system: You delegate.",
                        "outer history: outer | [system]");
    }

    @Test
    void whatRetrievalFindsIsSentToTheModelWithThePrompt() {
        start(RetrievingAgent.class);

        fire(new Lookup("can I get a refund?"));

        assertThat(trace()).hasSize(2);
        assertThat(trace().get(0))
                .startsWith("default: can I get a refund?")
                .contains("POLICY: no refund after 30 days");
        // The conversation keeps the prompt as it was sent
        assertThat(trace().get(1))
                .startsWith("history: can I get a refund?")
                .contains("POLICY: no refund after 30 days");
    }

    @Test
    void whatAnInputGuardrailRewritesStaysRewrittenInTheConversation() {
        start(CarefulAgent.class);

        fire(new Careful("my ssn 123"));

        assertThat(trace()).containsExactly("default: my ssn XXX", "history: my ssn XXX");
        ScriptedModel model = container.select(DefaultModel.class).get();
        assertThat(model.requests().stream()
                        .flatMap(request -> request.messages().stream())
                        .filter(UserMessage.class::isInstance)
                        .map(message -> ((UserMessage) message).singleText()))
                .noneMatch(text -> text.contains("ssn 123"));
    }

    @Test
    void anOutputGuardrailOfTheAgentRefusesAnAnswer() {
        start(CarefulAgent.class);

        fire(new Careful("say something forbidden"));

        assertThat(trace()).containsExactly("refused", "history: ");
    }

    @Test
    void aQueryThatFailsAfterAToolRanLeavesNoTraceInTheConversation() {
        start(EquippedAgent.class);

        fire(new Ask("[tool:orders bob] [then fail]"));

        // The tool ran, then the model failed: the handler was told, and the conversation is the system message
        // followed by the next prompt, with neither the failed prompt nor the request for the tool
        assertThat(trace()).hasSize(4);
        assertThat(trace().get(0)).isEqualTo("tool called for bob");
        assertThat(trace().get(1)).isEqualTo("refused: the model went down after the tool");
        assertThat(trace().get(2)).isEqualTo("system: You are terse.");
        ChatRequest afterFailure = preciseModel().requests().get(2);
        assertThat(afterFailure.messages().stream()
                        .map(message -> message.type().name()))
                .containsExactly("SYSTEM", "USER");
    }

    @Test
    void aGuardrailOfTheAgentRefusesAPrompt() {
        start(EquippedAgent.class);

        fire(new Ask("the secret is 42"));

        // The handler of the agent got the failure; the workflow went on, and the refused prompt left no trace
        assertThat(trace()).hasSize(3);
        assertThat(trace().get(0)).startsWith("refused: ").endsWith("The prompt holds a secret");
        assertThat(trace().subList(1, 3)).containsExactly("system: You are terse.", "history: [system]");
        assertThat(preciseModel().requests()).hasSize(2);
    }

    @Test
    void aQueryMadeByAToolStandsAlone() {
        start(EquippedAgent.class);

        fire(new Ask("[tool:summarise the report]"));

        // The tool asked the default model, without the settings of the agent, and outside the conversation
        assertThat(trace())
                .containsExactly(
                        "tool said: summary by default: summarise the report",
                        "system: You are terse.",
                        "history: [tool:summarise the report] | [system]");
    }

    @Agent
    @LlmSettings(chatModelName = "nowhere")
    static class MisnamedModelAgent {
        @Inject
        Trace trace;

        @Trigger
        void onAsk(@Observes Ask ask, LargeLanguageModel llm) {
            llm.query(ask.text());
        }

        @OnException
        void failed(LLMException e) {
            trace.add(e.getMessage());
        }
    }

    @Test
    void aChatModelThatDoesNotExistFailsTheQueriesOfTheAgent() {
        start(MisnamedModelAgent.class);

        fire(new Ask("hello"));

        assertThat(trace()).singleElement().asString().contains("no ChatModel bean named \"nowhere\"", "@LlmSettings");
    }

    @Agent
    @LlmSettings(contentRetrieverName = "nowhere")
    static class MisnamedRetrieverAgent {
        @Inject
        Trace trace;

        @Trigger
        void onAsk(@Observes Ask ask, LargeLanguageModel llm) {
            llm.query(ask.text());
        }

        @OnException
        void failed(LLMException e) {
            trace.add(e.getMessage());
        }
    }

    @Test
    void aRetrieverThatDoesNotExistFailsTheQueriesOfTheAgent() {
        start(MisnamedRetrieverAgent.class);

        fire(new Ask("hello"));

        assertThat(trace())
                .singleElement()
                .asString()
                .contains("no ContentRetriever bean is named \"nowhere\"", "contentRetrieverName");
        assertThat(container.select(DefaultModel.class).get().requests()).isEmpty();
    }

    /** Queries the model and leaves what happens in the trace. */
    abstract static class AskingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onAsk(@Observes Ask ask, LargeLanguageModel llm) {
            trace.add(llm.query(ask.text()));
        }

        @OnException
        void failed(LLMException e) {
            trace.add("failed: " + e.getMessage());
        }
    }

    @Agent
    @LlmSettings(inputGuardrailNames = {"noSecrets", "nowhere"})
    static class MisnamedInputGuardrailAgent extends AskingAgent {}

    @Agent
    @LlmSettings(outputGuardrailNames = "nowhere")
    static class MisnamedOutputGuardrailAgent extends AskingAgent {}

    @Agent
    @LlmSettings(tools = CustomerHistory.class, toolInputGuardrailNames = "nowhere")
    static class MisnamedToolInputGuardrailAgent extends AskingAgent {}

    @Agent
    @LlmSettings(tools = CustomerHistory.class, toolOutputGuardrailNames = "nowhere")
    static class MisnamedToolOutputGuardrailAgent extends AskingAgent {}

    /** Neither a bean nor a class that can be created without arguments. */
    public static class Unbuildable implements InputGuardrail {
        public Unbuildable(String needed) {}

        @Override
        public InputGuardrailResult validate(UserMessage userMessage) {
            return success();
        }
    }

    @Agent
    @LlmSettings(inputGuardrails = Unbuildable.class)
    static class UnbuildableGuardrailAgent extends AskingAgent {}

    private void assertTheModelIsNotAskedWithout(Class<?> agent, String... inTheFailure) {
        // NamedNoSecrets: the guardrail that one of the agents names beside the one that does not exist
        start(agent, NamedNoSecrets.class);

        fire(new Ask("the secret is 42"));

        // A guardrail that is declared and missing is not left out: the model is not asked at all
        assertThat(trace()).singleElement().asString().startsWith("failed: ").contains(inTheFailure);
        assertThat(container.select(DefaultModel.class).get().requests()).isEmpty();
    }

    @Test
    void anInputGuardrailThatDoesNotExistFailsTheQueriesOfTheAgent() {
        assertTheModelIsNotAskedWithout(
                MisnamedInputGuardrailAgent.class,
                "no InputGuardrail bean is named \"nowhere\"",
                "inputGuardrailNames");
    }

    @Test
    void anOutputGuardrailThatDoesNotExistFailsTheQueriesOfTheAgent() {
        assertTheModelIsNotAskedWithout(
                MisnamedOutputGuardrailAgent.class,
                "no OutputGuardrail bean is named \"nowhere\"",
                "outputGuardrailNames");
    }

    @Test
    void aToolGuardrailThatDoesNotExistFailsTheQueriesOfTheAgent() {
        assertTheModelIsNotAskedWithout(
                MisnamedToolInputGuardrailAgent.class,
                "no ToolInputGuardrail bean is named \"nowhere\"",
                "toolInputGuardrailNames");
        stop();
        assertTheModelIsNotAskedWithout(
                MisnamedToolOutputGuardrailAgent.class,
                "no ToolOutputGuardrail bean is named \"nowhere\"",
                "toolOutputGuardrailNames");
    }

    @Test
    void aGuardrailClassThatCannotBeCreatedFailsTheQueriesOfTheAgent() {
        assertTheModelIsNotAskedWithout(
                UnbuildableGuardrailAgent.class, Unbuildable.class.getName(), "inputGuardrails", "neither a bean");
    }

    /** A named guardrail that is a bean, for the name to be honoured. */
    @ApplicationScoped
    @Named("noSecrets")
    public static class NamedNoSecrets extends NoSecrets {}

    @Agent
    @LlmSettings(inputGuardrailNames = "noSecrets")
    static class NamedGuardrailAgent extends AskingAgent {}

    /** Not what the fix is about: that a name that does name a guardrail is still honoured. */
    @Test
    void aGuardrailNamedByItsBeanNameIsApplied() {
        start(NamedGuardrailAgent.class, NamedNoSecrets.class);

        fire(new Ask("the secret is 42"));

        assertThat(trace()).singleElement().asString().startsWith("failed: ").contains("The prompt holds a secret");
        assertThat(container.select(DefaultModel.class).get().requests()).isEmpty();
    }

    @Agent
    @LlmSettings(inputGuardrailNames = "#default")
    static class DefaultGuardrailAgent extends AskingAgent {}

    @Test
    void severalGuardrailsForTheDefaultOneAreToldAsSeveral() {
        // NoSecrets and Redaction are both input guardrails
        assertTheModelIsNotAskedWithout(
                DefaultGuardrailAgent.class, "several InputGuardrail beans can be the default one", "#default");
    }

    /** A class that looks as if it could be created, and cannot. */
    public static class Exploding implements ToolInputGuardrail {
        public Exploding() {
            throw new IllegalStateException("cannot be created");
        }

        @Override
        public ToolInputGuardrailResult validate(ToolInputGuardrailRequest request) {
            return success();
        }
    }

    @Agent
    @LlmSettings(tools = CustomerHistory.class, toolInputGuardrails = Exploding.class)
    static class ExplodingToolGuardrailAgent extends AskingAgent {}

    @Test
    void aToolGuardrailThatCannotBeCreatedFailsTheQueriesOfTheAgent() {
        assertTheModelIsNotAskedWithout(
                ExplodingToolGuardrailAgent.class, "only 0 of the 1 toolInputGuardrails could be found or created");
    }

    @Agent
    @LlmSettings(toolNames = {"summaries", "nowhere"})
    static class MisnamedToolAgent extends AskingAgent {}

    /** A tool that is neither a bean nor a class that can be created without arguments. */
    public static class UnbuildableTool {
        public UnbuildableTool(String needed) {}

        @Tool("The time")
        public String time() {
            return "noon";
        }
    }

    @Agent
    @LlmSettings(tools = {CustomerHistory.class, UnbuildableTool.class})
    static class UnbuildableToolAgent extends AskingAgent {}

    @Agent
    @LlmSettings(toolProviderNames = "nowhere")
    static class MisnamedToolProviderAgent extends AskingAgent {}

    @Test
    void aToolThatDoesNotExistFailsTheQueriesOfTheAgent() {
        assertTheModelIsNotAskedWithout(MisnamedToolAgent.class, "only 1 of the 2 toolNames could be found or created");
        stop();
        assertTheModelIsNotAskedWithout(UnbuildableToolAgent.class, "only 1 of the 2 tools could be found or created");
        stop();
        assertTheModelIsNotAskedWithout(
                MisnamedToolProviderAgent.class, "only 0 of the 1 toolProviderNames could be found or created");
    }

    @ApplicationScoped
    static class Augmentors {
        @Produces
        @ApplicationScoped
        @Named("augmentor")
        RetrievalAugmentor augmentor() {
            return DefaultRetrievalAugmentor.builder()
                    .contentRetriever(query -> List.of(Content.from("AUGMENTED: stock is low")))
                    .build();
        }
    }

    /** The augmentor takes precedence: the retriever, which names nothing, is not used. */
    @Agent
    @LlmSettings(retrievalAugmentorName = "augmentor", contentRetrieverName = "nowhere")
    static class AugmentedAgent extends AskingAgent {}

    @Test
    void aRetrieverThatIsNotUsedIsNotLookedFor() {
        start(AugmentedAgent.class, Augmentors.class);

        fire(new Ask("what about the stock?"));

        assertThat(trace()).singleElement().asString().startsWith("default: ").contains("AUGMENTED: stock is low");
    }

    record Typed(String text) {}

    /** What the model is to answer with: the scripted model never does. */
    public static class Verdict {
        public String decision;
    }

    @Agent
    static class TypedAgent {
        @Inject
        Trace trace;

        @Trigger
        void onTyped(@Observes Typed typed, LargeLanguageModel llm) {
            trace.add(llm.query("first"));
        }

        @Action
        void read(Typed typed, LargeLanguageModel llm) {
            trace.add("read " + llm.query(typed.text(), Verdict.class));
        }

        @Outcome
        void finish(LargeLanguageModel llm) {
            trace.add("history: " + llm.query("[history]"));
        }

        @OnException
        void unreadable(LLMException e) {
            trace.add("unreadable");
        }
    }

    @Test
    void anAnswerThatCannotBeReadLeavesNoTraceInTheConversation() {
        start(TypedAgent.class);

        fire(new Typed("second"));

        // The exchange whose answer was refused is gone, as the one of a query that failed: the workflow went on
        assertThat(trace()).containsExactly("default: first", "unreadable", "history: first");
    }

    /** A tool created for each agent that has it, and that asks the model while it is created. */
    @Dependent
    public static class WarmedUp {
        @Inject
        LargeLanguageModel llm;

        @Inject
        Trace trace;

        @PostConstruct
        void warmUp() {
            trace.add("warmed up with " + llm.query("warm up"));
        }

        @Tool("The weather")
        public String weather(@P("The town") String town) {
            return "sunny in " + town;
        }
    }

    /** A tool that takes the model of its agent while it is created. */
    @Dependent
    public static class Unwrapping {
        @Inject
        LargeLanguageModel llm;

        @Inject
        Trace trace;

        @PostConstruct
        void look() {
            trace.add("unwrapped " + llm.unwrap(ChatModel.class).chat("who are you?"));
        }

        @Tool("The weather")
        public String weather(@P("The town") String town) {
            return "sunny in " + town;
        }
    }

    @Agent
    @LlmSettings(chatModelName = "precise", tools = Unwrapping.class)
    static class UnwrappingAgent extends AskingAgent {}

    @Test
    void aToolThatUnwrapsTheModelWhileItIsCreatedGetsTheModelOfItsAgent() {
        start(UnwrappingAgent.class, Unwrapping.class);

        fire(new Ask("hello"));

        // Created once: unwrapping the model does not set the agent up
        assertThat(trace()).containsExactly("unwrapped precise: who are you?", "precise: hello");
    }

    @Agent
    @LlmSettings(chatModelName = "precise", tools = WarmedUp.class)
    static class WarmedUpAgent extends AskingAgent {}

    @Test
    void aToolThatAsksTheModelWhileItIsCreatedDoesNotSetTheAgentUpAgain() {
        start(WarmedUpAgent.class, WarmedUp.class);

        fire(new Ask("[tool:weather Grenoble]"));

        // Created once, and its own query stood alone, to the default model
        assertThat(trace()).containsExactly("warmed up with default: warm up", "tool said: sunny in Grenoble");
    }

    @Agent
    @LlmSettings(
            systemMessage = "Answer as {{persona}}.",
            tools = {Trace.class, Runnable.class})
    static class MistakenSettingsAgent {
        @Trigger
        void onAsk(@Observes Ask ask) {}
    }

    @Test
    void mistakesInTheSettingsAreDeploymentProblems() {
        assertThatThrownBy(() -> start(MistakenSettingsAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("systemMessage")
                .hasMessageContaining(Trace.class.getName() + ", which has no method annotated with @Tool")
                .hasMessageContaining(Runnable.class.getName() + ", an interface");
    }

    @Agent
    @LlmSettings(maxToolCallingRoundTrips = 0)
    static class EndlessToolsAgent {
        @Trigger
        void onAsk(@Observes Ask ask) {}
    }

    @Test
    void settingsThatCannotWorkAreDeploymentProblems() {
        assertThatThrownBy(() -> start(EndlessToolsAgent.class))
                .isInstanceOf(DeploymentException.class)
                .hasMessageContaining("maxToolCallingRoundTrips = 0")
                .hasMessageContaining(EndlessToolsAgent.class.getName());
    }
}
