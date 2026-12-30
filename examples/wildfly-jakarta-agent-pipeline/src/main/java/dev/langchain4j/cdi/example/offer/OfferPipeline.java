package dev.langchain4j.cdi.example.offer;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/**
 * A LangChain4j sequence: {@link TripAnalyst}, then {@link OfferWriter}. LangChain4j CDI makes it a bean, so a phase of
 * a Jakarta agent can use it like any other bean.
 */
@RegisterSequenceAgent(
        name = "offerPipeline",
        subAgentNames = {"tripAnalyst", "offerWriter"},
        outputKey = "offer")
public interface OfferPipeline {

    /**
     * Runs the two agents.
     *
     * @param trip the trip, in the words of the customer
     * @return the offer
     */
    String prepare(@V("trip") String trip);
}
