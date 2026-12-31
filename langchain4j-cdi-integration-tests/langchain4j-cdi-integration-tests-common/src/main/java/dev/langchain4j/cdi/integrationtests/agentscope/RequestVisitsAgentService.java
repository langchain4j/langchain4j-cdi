package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped sequence agent: its invocations of one request share an agentic scope. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        scope = RequestScoped.class,
        subAgentNames = {"visitAgent", "rememberingAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface RequestVisitsAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
