package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;

/** Composed agent run as a sub-agent. */
@SuppressWarnings("CdiManagedBeanInconsistencyInspection")
@RegisterSequenceAgent(
        name = "conversationAgent",
        subAgentNames = {"rememberingAgent"},
        outputKey = "answer")
public interface ConversationAgentService {

    /**
     * Runs the sequence.
     *
     * @return the answer of the sub-agent
     */
    String talk();
}
