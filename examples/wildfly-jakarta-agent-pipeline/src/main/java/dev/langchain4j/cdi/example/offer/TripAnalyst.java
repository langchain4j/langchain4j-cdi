package dev.langchain4j.cdi.example.offer;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/**
 * The first step of {@link OfferPipeline}: a LangChain4j agent. Its {@code @Agent} is the one of LangChain4j, on a
 * method, and not the one of Jakarta Agentic AI, on a class.
 */
@RegisterSimpleAgent(
        name = "tripAnalyst",
        // The bean that dev.langchain4j.cdi.plugin.chat-model.* declares in the configuration
        chatModelName = "chat-model",
        outputKey = "requirements")
public interface TripAnalyst {

    /**
     * Turns the words of the customer into what the car must offer.
     *
     * @param trip the trip, in the words of the customer
     * @return the requirements, which the next step reads under the output key of this agent
     */
    @Agent("Extracts what a trip requires from a rental car")
    @SystemMessage("You analyse trips for Miles of Smiles, a car rental company. You only state facts.")
    @UserMessage("""
            List in three short lines the number of seats, the luggage space and the kind of roads of this trip:
            {{trip}}""")
    String analyse(@V("trip") String trip);
}
