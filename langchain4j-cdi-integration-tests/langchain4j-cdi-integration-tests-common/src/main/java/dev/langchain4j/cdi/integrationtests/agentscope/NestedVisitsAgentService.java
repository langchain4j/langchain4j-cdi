package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped sequence agent whose sub-agent with a chat memory belongs to another composed agent. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        scope = RequestScoped.class,
        subAgentNames = {"visitAgent", "conversationAgent"},
        agentListenerName = "openScopes",
        outputKey = "visits")
public interface NestedVisitsAgentService {

    /**
     * Runs the sequence.
     *
     * @return the visits counted in the agentic scope
     */
    int visit();
}
