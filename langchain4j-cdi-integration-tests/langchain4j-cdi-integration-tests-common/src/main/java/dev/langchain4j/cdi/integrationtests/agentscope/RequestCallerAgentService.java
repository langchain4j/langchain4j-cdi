package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped agent whose sub-agents, a composed one and one with a chat memory, are request-scoped too. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        scope = RequestScoped.class,
        subAgentNames = {"requestCounter", "requestRememberingAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface RequestCallerAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
