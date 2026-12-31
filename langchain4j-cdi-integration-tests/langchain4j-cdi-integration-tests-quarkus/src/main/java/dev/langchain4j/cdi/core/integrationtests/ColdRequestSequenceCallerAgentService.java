package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/**
 * Like {@link RequestSequenceCallerAgentService}, for the test that creates it outside of a request: no other test may
 * use it.
 */
@RegisterSequenceAgent(
        subAgentNames = {
            "loopCounter",
            "registeredAgent-dev.langchain4j.cdi.core.integrationtests.RequestSequenceAgentService"
        },
        outputKey = "report")
public interface ColdRequestSequenceCallerAgentService {

    /**
     * Runs the sequence.
     *
     * @param count the initial count
     * @return the output of the request-scoped sequence
     */
    String run(@V("count") int count);
}
