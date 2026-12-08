package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

@RegisterSequenceAgent(
        subAgentNames = {"counterFromRegistry", "counterFromRegistry"},
        outputKey = "count")
public interface MyRegistrySequenceAgent {

    int count(@V("count") int count);
}
