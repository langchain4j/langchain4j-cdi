package dev.langchain4j.cdi.example.offer;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.logging.Logger;

/**
 * A Jakarta Agentic AI agent that has LangChain4j agents underneath: a {@link TripRequest} event starts its workflow,
 * and its action leaves the work with the model to {@link OfferPipeline}.
 *
 * <p>It does not use the {@code LargeLanguageModel} of the specification. What configures that model,
 * {@code @LlmSettings} included, does not apply to the LangChain4j agents, which have their own annotations.
 */
@Agent(description = "Prepares the offer of a car for a trip")
@WorkflowScoped
public class TripOfferAgent {

    private static final Logger LOGGER = Logger.getLogger(TripOfferAgent.class.getName());

    private static final int LONGEST_TRIP = 2000;

    @Inject
    OfferBoard board;

    @Trigger
    void received(@Observes TripRequest request) {
        LOGGER.info(() -> "[trigger] trip " + request.id());
    }

    /** A decision that returns {@code false} stops the workflow: no LangChain4j agent runs. */
    @Decision
    boolean worthAnOffer(TripRequest request) {
        return !request.trip().isBlank() && request.trip().length() <= LONGEST_TRIP;
    }

    /** The pipeline is a bean, so the phase receives it as a parameter. */
    @Action
    String prepare(TripRequest request, OfferPipeline pipeline) {
        LOGGER.info("[action] running the LangChain4j agents");
        return pipeline.prepare(request.trip());
    }

    /** Receives what the action returned. */
    @Outcome
    void publish(TripRequest request, String offer) {
        board.publish(request.id(), offer);
        LOGGER.info("[outcome] offer published");
    }
}
