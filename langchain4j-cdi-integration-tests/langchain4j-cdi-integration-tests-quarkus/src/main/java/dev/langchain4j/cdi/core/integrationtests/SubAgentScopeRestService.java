package dev.langchain4j.cdi.core.integrationtests;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/** JAX-RS endpoint for the integration tests of the composed agents run as sub-agents. */
@Path("/sub-agent-scope")
@Produces(MediaType.TEXT_PLAIN)
public class SubAgentScopeRestService {

    @Inject
    RequestSequenceCallerAgentService requestSequenceCaller;

    @Inject
    ColdRequestSequenceCallerAgentService coldCaller;

    @Inject
    InvalidMapperCallerAgentService invalidMapperCaller;

    /** Creates a new instance. */
    public SubAgentScopeRestService() {}

    /**
     * Runs the agent that has a request-scoped sub-agent.
     *
     * @return the output of the sub-agent
     */
    @GET
    @Path("/request")
    public String inRequest() {
        return requestSequenceCaller.run(0);
    }

    /**
     * Runs the same agent on a thread that has no request.
     *
     * @return the output of the sub-agent, or the root cause of the failure
     */
    @GET
    @Path("/no-request")
    public String outsideOfARequest() {
        return withoutRequest(() -> outcome(requestSequenceCaller::run));
    }

    /**
     * Creates an agent that has a request-scoped sub-agent on a thread that has no request, without running it.
     *
     * @return the description of the agent, or the root cause of the failure
     */
    @GET
    @Path("/cold/create")
    public String createOutsideOfARequest() {
        // toString() reaches the agent behind the client proxy, so it creates it
        return withoutRequest(() -> outcome(count -> coldCaller.toString()));
    }

    /**
     * Runs the agent created by {@link #createOutsideOfARequest()}.
     *
     * @return the output of the sub-agent
     */
    @GET
    @Path("/cold/run")
    public String runCold() {
        return coldCaller.run(0);
    }

    /**
     * Runs the agent whose sub-agent cannot be created.
     *
     * @return the root cause of the failure
     */
    @GET
    @Path("/invalid")
    public String invalid() {
        return outcome(invalidMapperCaller::run);
    }

    private static String withoutRequest(Supplier<String> call) {
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            return CompletableFuture.supplyAsync(call, executor).join();
        } finally {
            executor.shutdown();
        }
    }

    private static String outcome(IntFunction<Object> agent) {
        try {
            return String.valueOf(agent.apply(0));
        } catch (RuntimeException e) {
            Throwable root = e;
            while (root.getCause() != null) {
                root = root.getCause();
            }
            return root.getClass().getSimpleName() + ": " + root.getMessage();
        }
    }
}
