package dev.langchain4j.cdi.integrationtests;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** JAX-RS endpoint for registry agent integration testing. */
@Path("/registry-agent")
@Produces(MediaType.TEXT_PLAIN)
public class RegistryAgentRestService {

    @Inject
    RegistrySequenceAgentService registrySequence;

    @Inject
    RegistryCounterAgentService registryAgent;

    /** Creates a new instance. */
    public RegistryAgentRestService() {}

    /**
     * Runs the sequence made of an agent taken from the agents registry.
     *
     * @param count the initial count
     * @return the registry agent and the count after the sequence
     */
    @GET
    @Path("/{count}")
    public String count(@PathParam("count") int count) {
        return registryAgent + ":" + registrySequence.count(count);
    }
}
