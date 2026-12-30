package dev.langchain4j.cdi.agenticai.portableextension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.langchain4j.cdi.agenticai.llm.LangChain4jLargeLanguageModel;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LLMException;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.ObserverException;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Agents that query the {@code LargeLanguageModel} of this implementation, backed by a LangChain4j chat model. */
class AgenticAiLargeLanguageModelTest {

    /** Answers with the prompt; with the earlier prompts of the conversation for {@code [history]}. */
    @ApplicationScoped
    static class EchoModel implements ChatModel {
        @Override
        public ChatResponse doChat(ChatRequest request) {
            List<String> prompts = request.messages().stream()
                    .filter(UserMessage.class::isInstance)
                    .map(message -> ((UserMessage) message).singleText())
                    .toList();
            String last = prompts.get(prompts.size() - 1);
            if (last.contains("[fail]")) {
                throw new IllegalStateException("the model is down");
            }
            String answer = last.contains("[history]")
                    ? prompts.subList(0, prompts.size() - 1).stream().collect(Collectors.joining(" | "))
                    : last;
            return ChatResponse.builder().aiMessage(AiMessage.from(answer)).build();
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

    record Question(String text) {}

    /** Public: JSON Binding does not read a class it has no access to. */
    public record Verdict(String label, int score) {}

    record Review(String subject) {}

    record Followup(String text) {}

    record Outage(String text) {}

    @Agent
    static class RecallingAgent {
        @Inject
        Trace trace;

        @Trigger
        void onQuestion(@Observes Question question, LargeLanguageModel llm) {
            llm.query("Q: {}", question.text());
        }

        @Decision
        Verdict judge(LargeLanguageModel llm) {
            return llm.query("{\"label\":\"fine\",\"score\":3}", Verdict.class);
        }

        @Outcome
        void finish(Verdict verdict, LargeLanguageModel llm) {
            trace.add(verdict.label() + "/" + verdict.score() + " after " + llm.query("[history]"));
        }
    }

    @Agent
    @ApplicationScoped
    static class ReviewingAgent {
        @Inject
        Trace trace;

        @Inject
        Event<Followup> followups;

        @Inject
        LargeLanguageModel llm;

        @Trigger
        void onReview(@Observes Review review) {
            llm.query("review of " + review.subject());
        }

        @Action
        void askFollowup() {
            // Another workflow, which has a conversation of its own and ends before this one goes on
            followups.fire(new Followup("follow-up"));
        }

        @Outcome
        void finish() {
            trace.add("review remembers: " + llm.query("[history]"));
        }
    }

    @Agent
    static class FollowupAgent {
        @Inject
        Trace trace;

        @Trigger
        void onFollowup(@Observes Followup followup, LargeLanguageModel llm) {
            trace.add("follow-up remembers: [" + llm.query("[history]") + "]");
            llm.query(followup.text());
        }
    }

    @Agent
    static class OutageAgent {
        @Inject
        Trace trace;

        @Trigger
        void onOutage(@Observes Outage outage, LargeLanguageModel llm) {
            llm.query(outage.text());
        }

        @OnException
        void onModelFailure(LLMException e, Outage outage) {
            if (outage.text().contains("unhandled")) {
                throw e;
            }
            trace.add("handled: " + e.getCause().getMessage());
        }
    }

    private WeldContainer container;

    @BeforeEach
    void start() {
        container = new Weld()
                .disableDiscovery()
                .addExtension(new AgenticAiPortableExtension())
                .addBeanClasses(
                        EchoModel.class,
                        Trace.class,
                        RecallingAgent.class,
                        ReviewingAgent.class,
                        FollowupAgent.class,
                        OutageAgent.class)
                .initialize();
    }

    @AfterEach
    void stop() {
        container.close();
    }

    private List<String> trace() {
        return container.select(Trace.class).get().entries();
    }

    private void fire(Object event) {
        container.getBeanManager().getEvent().fire(event);
    }

    @Test
    void thePhasesOfAWorkflowShareOneConversation() {
        fire(new Question("why?"));

        assertThat(trace()).containsExactly("fine/3 after Q: why? | {\"label\":\"fine\",\"score\":3}");
    }

    @Test
    void eachWorkflowHasAConversationOfItsOwn() {
        fire(new Question("first"));
        fire(new Question("second"));

        assertThat(trace())
                .containsExactly(
                        "fine/3 after Q: first | {\"label\":\"fine\",\"score\":3}",
                        "fine/3 after Q: second | {\"label\":\"fine\",\"score\":3}");
    }

    @Test
    void aWorkflowStartedByAPhaseDoesNotShareTheConversationOfThatPhase() {
        fire(new Review("the plan"));
        // An application scoped agent, with the model injected in a field: still one conversation for each workflow
        fire(new Review("the code"));

        assertThat(trace())
                .containsExactly(
                        "follow-up remembers: []",
                        "review remembers: review of the plan",
                        "follow-up remembers: []",
                        "review remembers: review of the code");
    }

    @Test
    void outsideAnAgentTheModelIsUsableAndRemembersNothing() {
        LargeLanguageModel llm = container.select(LargeLanguageModel.class).get();

        assertThat(llm.query("hello {}", "there")).isEqualTo("hello there");
        assertThat(llm.query("[history]")).isEmpty();
    }

    @Test
    void theModelUnwrapsToItsImplementationAndToTheChatModel() {
        LargeLanguageModel llm = container.select(LargeLanguageModel.class).get();

        // Through the client proxy of the bean, which is not itself of the implementation class
        assertThat(llm).isNotInstanceOf(LangChain4jLargeLanguageModel.class);
        assertThat(llm.unwrap(Object.class)).isInstanceOf(LangChain4jLargeLanguageModel.class);
        LangChain4jLargeLanguageModel implementation = llm.unwrap(LangChain4jLargeLanguageModel.class);
        assertThat(implementation.query("hello")).isEqualTo("hello");
        assertThat(llm.unwrap(ChatModel.class).chat("direct")).isEqualTo("direct");
        assertThatThrownBy(() -> llm.unwrap(String.class)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFailureOfTheModelIsAnLlmExceptionTheAgentCanHandle() {
        fire(new Outage("[fail]"));

        assertThat(trace()).containsExactly("handled: the model is down");
        assertThatThrownBy(() -> fire(new Outage("[fail] unhandled")))
                .isInstanceOf(ObserverException.class)
                .hasCauseInstanceOf(LLMException.class);
    }
}
