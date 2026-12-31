package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;

/** Application-scoped sequence agent whose sub-agent is session-scoped. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        subAgentNames = {"sessionCounter"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface SharedOfSessionAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
