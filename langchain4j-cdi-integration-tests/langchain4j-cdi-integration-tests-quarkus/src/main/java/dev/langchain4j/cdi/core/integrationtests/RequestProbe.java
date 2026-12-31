package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.agentic.declarative.Output;
import dev.langchain4j.service.V;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.Dependent;
import jakarta.inject.Named;
import java.util.concurrent.atomic.AtomicInteger;

/** Dependent helper bean of {@link RequestSequenceAgentService}, which tells whether it outlived its agent. */
@Dependent
@Named("requestProbe")
public class RequestProbe {

    private static final AtomicInteger CREATED = new AtomicInteger();

    private final int id = CREATED.incrementAndGet();
    private boolean destroyed;

    /** Creates a new instance. */
    public RequestProbe() {}

    /**
     * Builds the output of the sequence.
     *
     * @param count the final count
     * @return the count, the state and the number of this instance
     */
    @Output
    public String output(@V("count") int count) {
        return count + (destroyed ? " destroyed " : " alive ") + id;
    }

    @PreDestroy
    void destroy() {
        destroyed = true;
    }
}
