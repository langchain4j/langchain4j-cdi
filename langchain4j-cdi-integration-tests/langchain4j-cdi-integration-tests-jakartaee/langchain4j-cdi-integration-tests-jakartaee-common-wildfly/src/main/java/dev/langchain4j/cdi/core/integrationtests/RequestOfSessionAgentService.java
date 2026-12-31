package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped sequence agent whose sub-agent is session-scoped. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        scope = RequestScoped.class,
        subAgentNames = {"sessionVisits"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface RequestOfSessionAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
