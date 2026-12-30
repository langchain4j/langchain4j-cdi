package dev.langchain4j.cdi.agenticai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.ai.agent.LLMException;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The contract of {@code LargeLanguageModel}, checked on our implementation with a model that answers with the prompt
 * it is sent: the protocol the TCK of the specification uses from 1.0.0-M2 on.
 */
class LangChain4jLargeLanguageModelTest {

    /**
     * Answers with the last prompt; fails for a prompt that contains {@code [tck:fail]}; answers with the earlier
     * prompts of the conversation, one a line, for a prompt that contains {@code [tck:history]}.
     */
    static class EchoModel implements ChatModel {
        final List<ChatRequest> requests = Collections.synchronizedList(new ArrayList<>());
        private RuntimeException failure;

        void failWith(RuntimeException exception) {
            failure = exception;
        }

        @Override
        public ChatResponse doChat(ChatRequest request) {
            requests.add(request);
            List<String> prompts = request.messages().stream()
                    .filter(UserMessage.class::isInstance)
                    .map(message -> ((UserMessage) message).singleText())
                    .toList();
            String last = prompts.get(prompts.size() - 1);
            if (failure != null) {
                throw failure;
            }
            if (last.contains("[tck:fail]")) {
                throw new IllegalStateException("the model is down");
            }
            String answer = last.contains("[tck:history]")
                    ? prompts.subList(0, prompts.size() - 1).stream().collect(Collectors.joining("\n"))
                    : answer(last);
            return ChatResponse.builder().aiMessage(AiMessage.from(answer)).build();
        }

        String answer(String prompt) {
            return prompt;
        }

        /** Through a method: the model is used through its client proxy, which has no fields. */
        List<ChatRequest> requests() {
            return requests;
        }

        List<ChatMessage> lastMessages() {
            return requests.get(requests.size() - 1).messages();
        }
    }

    @ApplicationScoped
    static class DefaultModel extends EchoModel {}

    @ApplicationScoped
    @Named("shouting")
    static class ShoutingModel extends EchoModel {
        @Override
        String answer(String prompt) {
            return prompt.toUpperCase();
        }
    }

    /** A workflow, as far as the facade can tell: an identifier and a place for a conversation. */
    static class Workflows implements ConversationSource {
        Object runId;
        ChatMemory memory;

        void begin(Object id) {
            runId = id;
            memory = null;
        }

        void end() {
            runId = null;
            memory = null;
        }

        @Override
        public Optional<Object> runId() {
            return Optional.ofNullable(runId);
        }

        @Override
        public Optional<ChatMemory> chatMemory(Supplier<ChatMemory> factory) {
            if (runId == null) {
                return Optional.empty();
            }
            if (memory == null) {
                memory = factory.get();
            }
            return Optional.of(memory);
        }

        @Override
        public Optional<Class<?>> agentClass() {
            return Optional.empty();
        }
    }

    enum Level {
        LOW,
        HIGH;

        @Override
        public String toString() {
            return "level " + ordinal();
        }
    }

    public record Verdict(String label, int score) {}

    public static class Ticket {
        public String title;
        public List<String> tags;
    }

    private WeldContainer container;
    private final Workflows workflows = new Workflows();
    private LangChain4jLargeLanguageModel llm;

    @BeforeEach
    void start() {
        start(DefaultModel.class);
    }

    private void start(Class<?>... beanClasses) {
        if (container != null) {
            llm.close();
            container.close();
        }
        container = new Weld().disableDiscovery().addBeanClasses(beanClasses).initialize();
        llm = new LangChain4jLargeLanguageModel(container.select(Object.class), workflows);
    }

    @AfterEach
    void stop() {
        TestLlmConfig.VALUES.clear();
        llm.close();
        container.close();
    }

    private EchoModel model() {
        return container.select(DefaultModel.class).get();
    }

    // ------------------------------------------------------------------ prompts

    @Test
    void aPromptIsSentAsItIs() {
        String prompt = "Summarise {{it}} and {{name}} on {{current_date}}: {name}, { }, 100%, $1, \\n";

        assertThat(llm.query(prompt)).isEqualTo(prompt);
        assertThat(model().lastMessages()).hasSize(1);
    }

    @Test
    void placeholdersAreReplacedInOrder() {
        assertThat(llm.query("{} is {} and {}", "risk", Level.HIGH, 3)).isEqualTo("risk is HIGH and 3");
        assertThat(llm.query("Order: {}", new Verdict("ok", 2))).isEqualTo("Order: {\"label\":\"ok\",\"score\":2}");
        assertThat(llm.query("Tags: {}", List.of("a", "b"))).isEqualTo("Tags: [\"a\",\"b\"]");
    }

    @Test
    void aParameterWithoutPlaceholderIsAppendedToThePrompt() {
        assertThat(llm.query("Classify this", new Verdict("ok", 2)))
                .isEqualTo("Classify this\n{\"label\":\"ok\",\"score\":2}");
    }

    @Test
    void parametersThatDoNotFitThePromptAreRefused() {
        assertThatThrownBy(() -> llm.query("{} and {}", "one")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("{}", "one", "two")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("none", "one", "two")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("{} and {}", Verdict.class, "one"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(model().requests()).isEmpty();
    }

    @Test
    void aNullPromptOrResultTypeIsRefused() {
        assertThatThrownBy(() -> llm.query((String) null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query(null, "parameter")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query(null, Verdict.class)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("prompt", (Class<?>) null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("prompt {}", (Class<?>) null, "parameter"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(model().requests()).isEmpty();
    }

    @Test
    void aPromptThatIsBlankOnceRenderedIsRefused() {
        assertThatThrownBy(() -> llm.query("")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("  \n")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("{}", "")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.query("{}", Verdict.class, " "))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
        assertThat(model().requests()).isEmpty();
    }

    @Test
    void aParameterThatContainsItselfIsRefused() {
        Map<String, Object> cyclic = new HashMap<>();
        cyclic.put("self", cyclic);

        assertThatThrownBy(() -> llm.query("{}", cyclic)).isInstanceOf(IllegalArgumentException.class);
        assertThat(model().requests()).isEmpty();
    }

    // ------------------------------------------------------------------ typed results

    @Test
    void aTypedResultIsReadFromTheAnswerWithJsonBinding() {
        Verdict verdict = llm.query("{\"label\":\"approved\",\"score\":7}", Verdict.class);
        Ticket ticket = llm.query("{\"title\":{},\"tags\":{}}", Ticket.class, "\"Printer\"", List.of("it", "urgent"));

        assertThat(verdict).isEqualTo(new Verdict("approved", 7));
        assertThat(ticket.title).isEqualTo("Printer");
        assertThat(ticket.tags).containsExactly("it", "urgent");
        // The prompt of a typed query is sent as it is too
        assertThat(((UserMessage) model().requests().get(0).messages().get(0)).singleText())
                .isEqualTo("{\"label\":\"approved\",\"score\":7}");
    }

    @Test
    void simpleTypesAreReadToo() {
        assertThat(llm.query("42", Integer.class)).isEqualTo(42);
        assertThat(llm.query("42", int.class)).isEqualTo(42);
        assertThat(llm.query("true", Boolean.class)).isTrue();
        assertThat(llm.query("2.5", Double.class)).isEqualTo(2.5);
        assertThat(llm.query("HIGH", Level.class)).isEqualTo(Level.HIGH);
        assertThat(llm.query("\"LOW\"", Level.class)).isEqualTo(Level.LOW);
        assertThat(llm.query(" high\n", Level.class)).isEqualTo(Level.HIGH);
        assertThat(llm.query("not JSON at all", String.class)).isEqualTo("not JSON at all");
    }

    @Test
    void jsonInAMarkdownCodeBlockIsRead() {
        assertThat(llm.query("```json\n{\"label\":\"ok\",\"score\":1}\n```", Verdict.class))
                .isEqualTo(new Verdict("ok", 1));
        assertThat(llm.query("```\n7\n```", Integer.class)).isEqualTo(7);
    }

    @Test
    void anAnswerThatCannotBeConvertedIsAnLlmException() {
        assertThatThrownBy(() -> llm.query("certainly! here it is", Verdict.class))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining(Verdict.class.getName())
                .hasMessageContaining("certainly! here it is")
                .hasCauseInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> llm.query("MEDIUM", Level.class)).isInstanceOf(LLMException.class);
        // A number that does not fit its type is not wrapped around
        assertThatThrownBy(() -> llm.query("99999999999", Integer.class)).isInstanceOf(LLMException.class);
        assertThatThrownBy(() -> llm.query("3.7", Integer.class)).isInstanceOf(LLMException.class);
        assertThatThrownBy(() -> llm.query("300", byte.class)).isInstanceOf(LLMException.class);
        assertThat(llm.query("99999999999", Long.class)).isEqualTo(99999999999L);
        assertThat(llm.query("7.0", Short.class)).isEqualTo((short) 7);
        assertThatThrownBy(() -> llm.query("null", Verdict.class)).isInstanceOf(LLMException.class);
    }

    // ------------------------------------------------------------------ failures

    @Test
    void aFailureOfTheModelIsAnLlmExceptionCausedByIt() {
        assertThatThrownBy(() -> llm.query("[tck:fail]"))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining("the model is down")
                .hasRootCauseInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> llm.query("[tck:fail] {}", Verdict.class, "now"))
                .isInstanceOf(LLMException.class);
    }

    @Test
    void anLlmExceptionOfTheModelIsNotWrappedInAnother() {
        LLMException thrown = new LLMException("from a query made by a tool");
        model().failWith(thrown);

        assertThatThrownBy(() -> llm.query("hello")).isSameAs(thrown);
    }

    @Test
    void aClosedModelRefusesQueries() {
        llm.query("hello");
        llm.close();

        assertThatThrownBy(() -> llm.query("again")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> llm.unwrap(ChatModel.class)).isInstanceOf(IllegalStateException.class);
        assertThat(llm.unwrap(Object.class)).isSameAs(llm);
    }

    @Test
    void withoutChatModelAQueryIsAnLlmExceptionThatSaysWhatIsMissing() {
        start(Workflows.class);

        assertThatThrownBy(() -> llm.query("hello"))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining("ChatModel")
                .hasMessageContaining(LangChain4jLargeLanguageModel.CHAT_MODEL_NAME_PROPERTY);
    }

    // ------------------------------------------------------------------ the chat model

    @Test
    void theChatModelCanBeNamedByConfiguration() {
        TestLlmConfig.VALUES.put(LangChain4jLargeLanguageModel.CHAT_MODEL_NAME_PROPERTY, "shouting");
        start(DefaultModel.class, ShoutingModel.class);

        assertThat(llm.query("hello")).isEqualTo("HELLO");
    }

    @Test
    void aConfiguredChatModelThatDoesNotExistIsAnLlmException() {
        TestLlmConfig.VALUES.put(LangChain4jLargeLanguageModel.CHAT_MODEL_NAME_PROPERTY, "missing");
        start(DefaultModel.class);

        assertThatThrownBy(() -> llm.query("hello"))
                .isInstanceOf(LLMException.class)
                .hasMessageContaining("\"missing\"");
    }

    @Test
    void unwrapGivesTheImplementationAndTheChatModel() {
        assertThat(llm.unwrap(Object.class)).isSameAs(llm);
        assertThat(llm.unwrap(LargeLanguageModel.class)).isSameAs(llm);
        assertThat(llm.unwrap(LangChain4jLargeLanguageModel.class)).isSameAs(llm);
        assertThat(llm.unwrap(ChatModel.class).chat("direct")).isEqualTo("direct");
        assertThat(llm.unwrap(DefaultModel.class)).isNotNull();
        assertThatThrownBy(() -> llm.unwrap(String.class)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.unwrap(ShoutingModel.class)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> llm.unwrap(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theBeanInstanceForwardsToTheModelAndUnwrapsToIt() {
        LargeLanguageModel bean = llm.asBeanInstance();

        assertThat(bean).isNotSameAs(llm);
        assertThat(bean.query("{} and {}", "one", "two")).isEqualTo("one and two");
        assertThat(bean.query("7", Integer.class)).isEqualTo(7);
        assertThat(bean.query("{}", Integer.class, 8)).isEqualTo(8);
        assertThat(bean.unwrap(Object.class)).isSameAs(llm);
        assertThat(bean.unwrap(LangChain4jLargeLanguageModel.class)).isSameAs(llm);
        assertThatThrownBy(() -> bean.unwrap(String.class)).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ conversations

    @Test
    void outsideAWorkflowEachQueryStandsAlone() {
        llm.query("first");
        llm.query("second");

        assertThat(llm.query("[tck:history]")).isEmpty();
        assertThat(model().lastMessages()).hasSize(1);
    }

    @Test
    void theQueriesOfAWorkflowAreOneConversation() {
        workflows.begin("run 1");
        llm.query("first");
        llm.query("{\"label\":\"second\",\"score\":2}", Verdict.class);

        assertThat(llm.query("[tck:history]")).isEqualTo("first\n{\"label\":\"second\",\"score\":2}");
        // The workflow holds the conversation: three prompts and three answers
        assertThat(workflows.memory.messages()).hasSize(6);
    }

    @Test
    void aConversationEndsWithItsWorkflow() {
        workflows.begin("run 1");
        llm.query("first");
        workflows.end();

        workflows.begin("run 2");
        assertThat(llm.query("[tck:history]")).isEmpty();
        workflows.end();

        // And a later workflow that happens to have the same identifier starts anew as well
        workflows.begin("run 1");
        assertThat(llm.query("[tck:history]")).isEmpty();
        workflows.end();
        assertThat(llm.query("[tck:history]")).isEmpty();
    }

    @Test
    void aFailedQueryDoesNotEndTheConversation() {
        workflows.begin("run 1");
        llm.query("first");
        assertThatThrownBy(() -> llm.query("[tck:fail]")).isInstanceOf(LLMException.class);

        // The prompt that failed is not part of the conversation
        assertThat(llm.query("[tck:history]")).isEqualTo("first");
        assertThat(workflows.memory.messages())
                .extracting(message -> message.type().name())
                .containsExactly("USER", "AI", "USER", "AI");
    }

    @Test
    void workflowsOnSeveralThreadsHaveSeparateConversations() throws Exception {
        ThreadLocal<Workflows> perThread = ThreadLocal.withInitial(Workflows::new);
        ConversationSource source = new ConversationSource() {
            @Override
            public Optional<Object> runId() {
                return perThread.get().runId();
            }

            @Override
            public Optional<ChatMemory> chatMemory(Supplier<ChatMemory> factory) {
                return perThread.get().chatMemory(factory);
            }

            @Override
            public Optional<Class<?>> agentClass() {
                return Optional.empty();
            }
        };
        LangChain4jLargeLanguageModel shared =
                new LangChain4jLargeLanguageModel(container.select(Object.class), source);
        ExecutorService threads = Executors.newFixedThreadPool(4);
        try {
            List<Future<String>> histories = new ArrayList<>();
            for (int i = 0; i < 12; i++) {
                String id = "run " + i;
                histories.add(threads.submit(() -> {
                    perThread.get().begin(id);
                    try {
                        shared.query(id + " first");
                        shared.query(id + " second");
                        return shared.query("[tck:history]");
                    } finally {
                        perThread.get().end();
                    }
                }));
            }
            for (int i = 0; i < histories.size(); i++) {
                assertThat(histories.get(i).get(20, TimeUnit.SECONDS))
                        .isEqualTo("run " + i + " first\nrun " + i + " second");
            }
        } finally {
            threads.shutdownNow();
            shared.close();
        }
    }
}
