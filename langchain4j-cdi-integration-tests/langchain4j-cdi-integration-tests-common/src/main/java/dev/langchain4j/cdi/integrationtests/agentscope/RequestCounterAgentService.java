package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped composed agent, called directly and as the sub-agent of others. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        name = "requestCounter",
        scope = RequestScoped.class,
        subAgentNames = {"visitAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface RequestCounterAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
