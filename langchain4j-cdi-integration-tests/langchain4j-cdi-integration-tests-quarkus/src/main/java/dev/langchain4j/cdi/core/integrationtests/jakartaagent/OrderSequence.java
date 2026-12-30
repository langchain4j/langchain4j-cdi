package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/** A LangChain4j sequence whose only step is the Jakarta agent {@link OrderAgent}. */
@RegisterSequenceAgent(
        subAgentNames = {"orderAgent"},
        outputKey = "orderAgent")
public interface OrderSequence {

    /**
     * Runs the sequence.
     *
     * @param order the event of the agent, under the default key of its type
     * @return what the agent produced
     */
    OrderPriced run(@V("orderPlaced") OrderPlaced order);
}
