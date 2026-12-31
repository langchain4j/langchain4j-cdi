package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterParallelMapperAgent;
import dev.langchain4j.service.V;

/** Mapper agent that cannot be created: it has no {@code itemsKey}. */
@RegisterParallelMapperAgent(
        itemsKey = "",
        subAgentNames = {"loopCounter"})
public interface InvalidMapperAgentService {

    /**
     * Never runs.
     *
     * @param count the initial count
     * @return nothing
     */
    Object run(@V("count") int count);
}
