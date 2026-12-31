package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.SessionScoped;

/** Session-scoped sequence agent without a chat memory. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        name = "sessionCounter",
        scope = SessionScoped.class,
        subAgentNames = {"visitAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface SessionCounterAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
