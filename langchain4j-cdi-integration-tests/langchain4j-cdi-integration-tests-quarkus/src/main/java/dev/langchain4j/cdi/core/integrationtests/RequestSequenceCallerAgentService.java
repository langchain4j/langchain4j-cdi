package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/**
 * Application-scoped sequence agent whose second sub-agent is the request-scoped {@link RequestSequenceAgentService}.
 * Neither has a name, so that LangChain4j gives them the same one.
 */
@RegisterSequenceAgent(
        subAgentNames = {
            "loopCounter",
            "registeredAgent-dev.langchain4j.cdi.core.integrationtests.RequestSequenceAgentService"
        },
        outputKey = "report")
public interface RequestSequenceCallerAgentService {

    /**
     * Runs the sequence.
     *
     * @param count the initial count
     * @return the output of the request-scoped sequence
     */
    String run(@V("count") int count);
}
