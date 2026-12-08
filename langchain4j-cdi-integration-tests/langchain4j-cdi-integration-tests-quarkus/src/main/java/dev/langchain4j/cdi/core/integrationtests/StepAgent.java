package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.ActivationCondition;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

/** A non-AI agent: a normal-scoped bean with an {@code @Agent} method, using an injected bean. */
@ApplicationScoped
@Named("stepAgent")
public class StepAgent {

    @Inject
    LoopLimit limit;

    /** Creates a new instance. */
    public StepAgent() {}

    /**
     * Adds the limit to the count.
     *
     * @param count the current count
     * @return the new count
     */
    @Agent(name = "step", description = "Adds the limit to the count", outputKey = "count")
    public int addLimit(@V("count") int count) {
        return count + limit.max();
    }

    /**
     * Lets the agent run only below the limit.
     *
     * @param count the current count
     * @return whether the agent runs
     */
    @ActivationCondition
    public boolean belowLimit(@V("count") int count) {
        return count < limit.max();
    }
}
