package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Named;

/** A non-AI sub-agent incrementing the {@code count} state. */
@Dependent
@Named("loopCounter")
public class LoopCounter {

    /** Creates a new instance. */
    public LoopCounter() {}

    /**
     * Increments the count.
     *
     * @param count the current count
     * @return the incremented count
     */
    @Agent(outputKey = "count")
    public int increment(@V("count") int count) {
        return count + 1;
    }
}
