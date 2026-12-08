package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.service.V;

/** Loop agent whose exit condition and output come from the {@link LoopHelpers} bean. */
@RegisterLoopAgent(
        subAgentNames = {"loopCounter"},
        maxIterations = 10,
        helperNames = {"loopHelpers"})
public interface HelperLoopAgentService {

    /**
     * Counts from the given value until the helper bean stops the loop.
     *
     * @param count the initial count
     * @return the output built by the helper bean
     */
    String count(@V("count") int count);
}
