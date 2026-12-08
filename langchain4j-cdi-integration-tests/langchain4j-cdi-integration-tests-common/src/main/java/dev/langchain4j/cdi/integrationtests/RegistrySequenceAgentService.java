package dev.langchain4j.cdi.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/** Sequence agent running the registry agent twice. */
@RegisterSequenceAgent(
        subAgentNames = {"counterFromRegistry", "counterFromRegistry"},
        outputKey = "count")
public interface RegistrySequenceAgentService {

    /**
     * Runs the sequence.
     *
     * @param count the initial count
     * @return the count after the sequence
     */
    int count(@V("count") int count);
}
