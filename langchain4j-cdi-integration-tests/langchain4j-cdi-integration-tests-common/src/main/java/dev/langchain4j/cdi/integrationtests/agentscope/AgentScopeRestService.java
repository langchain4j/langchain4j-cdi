package dev.langchain4j.cdi.integrationtests.agentscope;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** JAX-RS endpoint testing that an agentic scope is bound to the CDI scope of its agent. */
@Path("/agent-scope")
@Produces(MediaType.TEXT_PLAIN)
public class AgentScopeRestService {

    @Inject
    RequestVisitsAgentService agent;

    @Inject
    NestedVisitsAgentService nestedAgent;

    @Inject
    RequestCounterAgentService requestCounter;

    @Inject
    SharedCallerAgentService sharedCaller;

    @Inject
    RequestCallerAgentService requestCaller;

    @Inject
    DependentCallerAgentService dependentCaller;

    @Inject
    OpenScopes scopes;

    @Inject
    RecordedMemories memories;

    /** Creates a new instance. */
    public AgentScopeRestService() {}

    /**
     * Invokes the agent twice in the request.
     *
     * @return the two counts, then the state at the end of the request
     */
    @GET
    @Path("/direct")
    public String direct() {
        return agent.visit() + "," + agent.visit() + "," + state();
    }

    /**
     * Invokes twice in the request the agent that has a composed sub-agent.
     *
     * @return the two counts, then the state at the end of the request
     */
    @GET
    @Path("/nested")
    public String nested() {
        return nestedAgent.visit() + "," + nestedAgent.visit() + "," + state();
    }

    /**
     * Invokes twice the application-scoped agent whose sub-agent is request-scoped.
     *
     * @return the counts, then the state at the end of the request
     */
    @GET
    @Path("/shared-caller")
    public String sharedCaller() {
        return sharedCaller.visit() + "," + sharedCaller.visit() + "," + state();
    }

    /**
     * Invokes twice the request-scoped agent whose sub-agents are request-scoped.
     *
     * @return the counts, then the state at the end of the request
     */
    @GET
    @Path("/request-caller")
    public String requestCaller() {
        return requestCaller.visit() + "," + requestCaller.visit() + "," + state();
    }

    /**
     * Invokes twice the request-scoped agent whose sub-agent is dependent.
     *
     * @return the counts, then the state at the end of the request
     */
    @GET
    @Path("/dependent-caller")
    public String dependentCaller() {
        return dependentCaller.visit() + "," + dependentCaller.visit() + "," + state();
    }

    /**
     * Invokes a request-scoped agent directly, and through an application-scoped one, in turn.
     *
     * @return the counts, then the state at the end of the request
     */
    @GET
    @Path("/direct-and-shared")
    public String directAndShared() {
        return requestCounter.visit() + "," + sharedCaller.visit() + "," + requestCounter.visit() + ","
                + sharedCaller.visit() + "," + state();
    }

    /**
     * The same, the direct invocations second.
     *
     * @return the counts, then the state at the end of the request
     */
    @GET
    @Path("/shared-and-direct")
    public String sharedAndDirect() {
        return sharedCaller.visit() + "," + requestCounter.visit() + "," + sharedCaller.visit() + ","
                + requestCounter.visit() + "," + state();
    }

    /**
     * Invokes a request-scoped agent directly, and through another request-scoped one, in turn.
     *
     * @return the counts, then the state at the end of the request
     */
    @GET
    @Path("/direct-and-request")
    public String directAndRequest() {
        return requestCaller.visit() + "," + requestCounter.visit() + "," + requestCaller.visit() + ","
                + requestCounter.visit() + "," + state();
    }

    /**
     * Tells what is alive.
     *
     * @return the number of agentic scopes, and of messages in the chat memories
     */
    @GET
    @Path("/state")
    public String state() {
        return scopes.count() + "," + memories.messages();
    }
}
