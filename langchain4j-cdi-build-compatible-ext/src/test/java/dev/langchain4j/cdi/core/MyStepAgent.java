package dev.langchain4j.cdi.core;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.ActivationCondition;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

/** A non-AI agent: a normal-scoped bean with an {@code @Agent} method, using an injected bean. */
@ApplicationScoped
@Named("stepAgent")
public class MyStepAgent {

    @Inject
    MyLoopLimit limit;

    @Agent(name = "step", description = "Adds the limit to the count", outputKey = "count")
    public int addLimit(@V("count") int count) {
        return count + limit.max();
    }

    @ActivationCondition
    public boolean belowLimit(@V("count") int count) {
        return count < limit.max();
    }
}
