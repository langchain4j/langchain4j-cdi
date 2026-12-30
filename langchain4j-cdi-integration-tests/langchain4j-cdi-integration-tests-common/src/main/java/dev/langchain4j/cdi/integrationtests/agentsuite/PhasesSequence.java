package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;

/** A LangChain4j sequence whose only step is the Jakarta agent {@link PhasesAgent}. */
@RegisterSequenceAgent(
        subAgentNames = {"phasesAgent"},
        outputKey = "phasesAgent")
public interface PhasesSequence {

    /**
     * Runs the sequence.
     *
     * @param request the event of the agent, under the default key of its type
     * @return the last value a phase of the agent returned
     */
    String run(@V("request") PhasesAgent.Request request);
}
