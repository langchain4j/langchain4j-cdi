package dev.langchain4j.cdi.core;

import jakarta.enterprise.context.ApplicationScoped;

/** A bean injected into {@link MyLoopHelpers}. */
@ApplicationScoped
public class MyLoopLimit {

    public int max() {
        return 3;
    }
}
