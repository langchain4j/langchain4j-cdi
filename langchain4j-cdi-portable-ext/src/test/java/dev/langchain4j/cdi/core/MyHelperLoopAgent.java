package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.service.V;

@RegisterLoopAgent(
        subAgentNames = {"loopCounter"},
        maxIterations = 10,
        helperNames = {"loopHelpers"})
public interface MyHelperLoopAgent {

    String count(@V("count") int count);
}
