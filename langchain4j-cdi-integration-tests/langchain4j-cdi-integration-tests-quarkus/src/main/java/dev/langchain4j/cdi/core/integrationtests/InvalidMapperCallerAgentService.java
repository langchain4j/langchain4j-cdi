package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/** Sequence agent whose sub-agent, {@link InvalidMapperAgentService}, cannot be created. */
@RegisterSequenceAgent(
        subAgentNames = {"registeredAgent-dev.langchain4j.cdi.core.integrationtests.InvalidMapperAgentService"})
public interface InvalidMapperCallerAgentService {

    /**
     * Never runs.
     *
     * @param count the initial count
     * @return nothing
     */
    Object run(@V("count") int count);
}
