package dev.langchain4j.cdi.mcp.modulepathconsumer;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.LlmSettings;
import dev.langchain4j.cdi.agenticai.SubAgent;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;

/**
 * Compile-time proof that the Jakarta Agentic AI module exports everything {@code docs/content/jakarta-agentic-ai.md}
 * documents as user-facing: {@code @LlmSettings} and {@code @SubAgent} on an agent, and {@code AgentRunner} with
 * {@code WorkflowState} and {@code WorkflowFailedException} to run one from code. The types of the specification and of
 * CDI come with the module, which requires them transitively.
 *
 * <p>Nothing here is executed, see {@link DocumentedMcpApiConsumer}.
 */
@Agent(description = "Exercises the documented agent API")
@WorkflowScoped
@LlmSettings(chatModelName = "chat-model", systemMessage = "Answer in one word.")
@SubAgent(inputKey = "question", outputKey = "answer", outputType = String.class)
public class DocumentedAgenticAiApiConsumer {

    /** The event that starts the agent. */
    public record Question(String text) {}

    @Trigger
    void asked(@Observes Question question) {}

    @Action
    String answer(Question question, LargeLanguageModel model) {
        return model.query("{}", question.text());
    }

    /** Runs the agent from code, as an application does with an injected {@code AgentRunner}. */
    static String run(AgentRunner runner, Question question) {
        try {
            WorkflowState state = runner.run(DocumentedAgenticAiApiConsumer.class, question);
            return String.valueOf(state);
        } catch (WorkflowFailedException e) {
            return String.valueOf(e.getCause());
        }
    }
}
