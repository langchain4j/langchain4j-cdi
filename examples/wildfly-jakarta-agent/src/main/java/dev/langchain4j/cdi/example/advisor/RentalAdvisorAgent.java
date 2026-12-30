package dev.langchain4j.cdi.example.advisor;

import dev.langchain4j.cdi.agenticai.LlmSettings;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.logging.Logger;

/**
 * A Jakarta Agentic AI agent: its methods are the phases of a workflow that an {@link Inquiry} event starts.
 *
 * <p>The agent is {@code @WorkflowScoped}: one instance for each workflow. The scope is declared because this archive
 * only discovers the classes that have a bean defining annotation, and a server may not know the stereotype
 * {@code @Agent} as one. The annotations come from {@code jakarta.ai.agent}; {@link LlmSettings} is what LangChain4j
 * CDI adds, here the chat model the workflow talks to and the system message of their conversation.
 */
@Agent(description = "Advises a customer of Miles of Smiles on the car to rent")
@WorkflowScoped
@LlmSettings(
        // The bean that dev.langchain4j.cdi.plugin.chat-model.* declares in the configuration
        chatModelName = "chat-model",
        systemMessage =
                "You work at the desk of Miles of Smiles, a car rental company. You answer in two sentences at most.")
public class RentalAdvisorAgent {

    private static final Logger LOGGER = Logger.getLogger(RentalAdvisorAgent.class.getName());

    private static final int LONGEST_NEED = 500;

    @Inject
    AdviceBoard board;

    @Trigger
    void received(@Observes Inquiry inquiry) {
        LOGGER.info(() -> "[trigger] inquiry " + inquiry.id());
    }

    /** A decision that returns {@code false} stops the workflow: the model is not asked. */
    @Decision
    boolean worthAsking(Inquiry inquiry) {
        boolean worthAsking = !inquiry.need().isBlank() && inquiry.need().length() <= LONGEST_NEED;
        LOGGER.info(() -> "[decision] worth asking: " + worthAsking);
        return worthAsking;
    }

    /** The parameters are given by type: the event, and the model. What the action returns is kept for later. */
    @Action
    Advice advise(Inquiry inquiry, LargeLanguageModel model) {
        LOGGER.info("[action] asking the model");
        return new Advice(model.query(
                "A customer needs a car for this: {}\nRecommend one category of car among city car, family car,"
                        + " van, convertible and SUV, and say why.",
                inquiry.need()));
    }

    /** Receives what the action returned. */
    @Outcome
    void publish(Inquiry inquiry, Advice advice) {
        board.publish(inquiry.id(), advice.text());
        LOGGER.info("[outcome] advice published");
    }
}
