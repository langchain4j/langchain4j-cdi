package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;
import jakarta.enterprise.context.RequestScoped;

/** Request-scoped sequence agent of two steps, whose output comes from the {@link RequestProbe} bean. */
@RegisterSequenceAgent(
        scope = RequestScoped.class,
        subAgentNames = {"loopCounter", "loopCounter"},
        helperNames = {"requestProbe"},
        outputKey = "report")
public interface RequestSequenceAgentService {

    /**
     * Runs the sequence.
     *
     * @param count the initial count
     * @return the output built by the helper bean
     */
    String run(@V("count") int count);
}
