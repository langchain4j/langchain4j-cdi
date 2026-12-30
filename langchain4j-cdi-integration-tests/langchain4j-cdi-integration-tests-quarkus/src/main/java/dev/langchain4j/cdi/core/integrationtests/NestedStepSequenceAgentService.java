package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/** Sequence agent whose only sub-agent is another composed agent, {@link StepSequenceAgentService}. */
@RegisterSequenceAgent(
        subAgentNames = {"registeredAgent-dev.langchain4j.cdi.core.integrationtests.StepSequenceAgentService"},
        outputKey = "count")
public interface NestedStepSequenceAgentService {

    /**
     * Runs the sequence.
     *
     * @param count the initial count
     * @return the count after the sequence
     */
    int run(@V("count") int count);
}
