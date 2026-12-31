package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped agent whose sub-agent with a chat memory is dependent. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        scope = RequestScoped.class,
        subAgentNames = {"visitAgent", "dependentRememberingAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface DependentCallerAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
