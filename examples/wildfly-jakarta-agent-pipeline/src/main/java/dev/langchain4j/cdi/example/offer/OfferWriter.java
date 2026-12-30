package dev.langchain4j.cdi.example.offer;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;

/** The second step of {@link OfferPipeline}: writes to the customer from what {@link TripAnalyst} found. */
@RegisterSimpleAgent(
        name = "offerWriter",
        // The bean that dev.langchain4j.cdi.plugin.chat-model.* declares in the configuration
        chatModelName = "chat-model",
        outputKey = "offer")
public interface OfferWriter {

    /**
     * Writes the offer.
     *
     * @param requirements what the previous step left under its output key
     * @return the offer
     */
    @Agent("Writes the offer of a rental car")
    @SystemMessage("You write to the customers of Miles of Smiles, a car rental company. You are warm and brief.")
    @UserMessage("""
            Offer one category of car among city car, family car, van, convertible and SUV, in three sentences at
            most, to a customer with these requirements:
            {{requirements}}""")
    String write(@V("requirements") String requirements);
}
