package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;

/** Application-scoped agent whose sub-agent is request-scoped. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        subAgentNames = {"requestCounter"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface SharedCallerAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
