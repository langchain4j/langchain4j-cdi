package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.SessionScoped;

/** Session-scoped sequence agent whose sub-agent with a chat memory is request-scoped. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        scope = SessionScoped.class,
        subAgentNames = {"visitAgent", "requestRememberingAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface SessionCallerAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
