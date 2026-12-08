package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

@RegisterSequenceAgent(
        subAgentNames = {"stepAgent"},
        outputKey = "count")
public interface MyStepSequenceAgent {

    int run(@V("count") int count);
}
