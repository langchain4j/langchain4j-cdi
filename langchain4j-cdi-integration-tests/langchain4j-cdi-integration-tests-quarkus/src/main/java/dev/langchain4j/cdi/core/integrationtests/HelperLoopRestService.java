package dev.langchain4j.cdi.core.integrationtests;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** JAX-RS endpoint for helper bean integration testing. */
@Path("/helper-loop")
@Produces(MediaType.TEXT_PLAIN)
public class HelperLoopRestService {

    @Inject
    HelperLoopAgentService loopAgent;

    @Inject
    StepSequenceAgentService stepSequence;

    @Inject
    NestedStepSequenceAgentService nestedStepSequence;

    /** Creates a new instance. */
    public HelperLoopRestService() {}

    /**
     * Runs the loop agent from zero.
     *
     * @return the output built by the helper bean
     */
    @GET
    public String count() {
        return loopAgent.count(0);
    }

    /**
     * Runs the sequence made of a non-AI agent bean.
     *
     * @param count the initial count
     * @return the count after the sequence
     */
    @GET
    @Path("/non-ai/{count}")
    public int nonAiAgent(@PathParam("count") int count) {
        return stepSequence.run(count);
    }

    /**
     * Runs the sequence made of another sequence.
     *
     * @param count the initial count
     * @return the count after the sequence
     */
    @GET
    @Path("/nested/{count}")
    public int nestedAgent(@PathParam("count") int count) {
        return nestedStepSequence.run(count);
    }
}
