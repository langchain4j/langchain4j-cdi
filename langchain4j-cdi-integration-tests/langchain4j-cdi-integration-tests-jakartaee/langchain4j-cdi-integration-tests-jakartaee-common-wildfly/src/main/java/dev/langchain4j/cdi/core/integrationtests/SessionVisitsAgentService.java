package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.SessionScoped;

/** Session-scoped sequence agent: its invocations of one HTTP session share an agentic scope. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        name = "sessionVisits",
        scope = SessionScoped.class,
        subAgentNames = {"visitAgent", "rememberingAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface SessionVisitsAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
