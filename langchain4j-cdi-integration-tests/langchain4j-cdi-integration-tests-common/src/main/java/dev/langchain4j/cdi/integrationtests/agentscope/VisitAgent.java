package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.scope.AgenticScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;

/** A non-AI agent that counts its runs in the agentic scope. */
@ApplicationScoped
@Named("visitAgent")
public class VisitAgent {

    /** Creates a new instance. */
    public VisitAgent() {}

    /**
     * Counts a visit.
     *
     * @param scope the agentic scope holding the count
     * @return the new count
     */
    @Agent(name = "visit", description = "Counts the visits", outputKey = "visits")
    public int visit(AgenticScope scope) {
        return scope.readState("visits", 0) + 1;
    }
}
