package dev.langchain4j.cdi.core;

import dev.langchain4j.agentic.declarative.ExitCondition;
import dev.langchain4j.agentic.declarative.Output;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.inject.Named;

/** Helper bean of {@link MyHelperLoopAgent}: its helper methods use an injected bean. */
@ApplicationScoped
@Named("loopHelpers")
public class MyLoopHelpers {

    @Inject
    MyLoopLimit limit;

    @ExitCondition
    public boolean done(@V("count") int count) {
        return count >= limit.max();
    }

    @Output
    public String output(@V("count") int count) {
        return "stopped at " + count + " of " + limit.max();
    }
}
