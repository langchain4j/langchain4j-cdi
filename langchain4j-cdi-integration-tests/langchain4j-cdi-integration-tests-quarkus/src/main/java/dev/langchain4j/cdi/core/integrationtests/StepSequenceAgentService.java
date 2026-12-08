package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/** Sequence agent whose only sub-agent is the non-AI {@link StepAgent} bean. */
@RegisterSequenceAgent(
        subAgentNames = {"stepAgent"},
        outputKey = "count")
public interface StepSequenceAgentService {

    /**
     * Runs the sequence.
     *
     * @param count the initial count
     * @return the count after the sequence
     */
    int run(@V("count") int count);
}
