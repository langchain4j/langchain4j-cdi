package dev.langchain4j.cdi.core.integrationtests;

import jakarta.enterprise.context.ApplicationScoped;

/** A bean injected into {@link LoopHelpers}. */
@ApplicationScoped
public class LoopLimit {

    /** Creates a new instance. */
    public LoopLimit() {}

    /**
     * Returns the count at which the loop stops.
     *
     * @return the maximum count
     */
    public int max() {
        return 3;
    }
}
