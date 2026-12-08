package dev.langchain4j.cdi.core.integrationtests;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** JAX-RS endpoint for helper bean integration testing. */
@Path("/helper-loop")
@Produces(MediaType.TEXT_PLAIN)
public class HelperLoopRestService {

    @Inject
    HelperLoopAgentService loopAgent;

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
}
