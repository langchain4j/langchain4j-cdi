package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agentic.declarative.ExitCondition;
import dev.langchain4j.agentic.declarative.Output;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

/** Helper bean of {@link HelperLoopAgentService}: its helper methods use an injected bean. */
@ApplicationScoped
@Named("loopHelpers")
public class LoopHelpers {

    @Inject
    LoopLimit limit;

    /** Creates a new instance. */
    public LoopHelpers() {}

    /**
     * Stops the loop once the limit is reached.
     *
     * @param count the current count
     * @return whether the loop is done
     */
    @ExitCondition
    public boolean done(@V("count") int count) {
        return count >= limit.max();
    }

    /**
     * Builds the output of the loop.
     *
     * @param count the final count
     * @return the output
     */
    @Output
    public String output(@V("count") int count) {
        return "stopped at " + count + " of " + limit.max();
    }
}
