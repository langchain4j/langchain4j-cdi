package dev.langchain4j.cdi.core.integrationtests;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;

/** JAX-RS endpoint testing that an agentic scope lives as long as the HTTP session of its agent. */
@Path("/agent-scope-session")
@Produces(MediaType.TEXT_PLAIN)
public class SessionScopeRestService {

    @Inject
    SessionVisitsAgentService agent;

    @Inject
    SessionCallerAgentService caller;

    @Inject
    RequestOfSessionAgentService requestAgent;

    @Inject
    SharedOfSessionAgentService sharedAgent;

    @Inject
    SessionCounterAgentService counter;

    /** Creates a new instance. */
    public SessionScopeRestService() {}

    /**
     * Invokes the agent once, in the session of the request or a new one.
     *
     * @param request the HTTP request
     * @return the visits counted for the session
     */
    @GET
    @Path("/visit")
    public int visit(@Context HttpServletRequest request) {
        request.getSession(true);
        return agent.visit();
    }

    /**
     * Invokes once the session-scoped agent whose sub-agent is request-scoped.
     *
     * @param request the HTTP request
     * @return the visits counted for the session
     */
    @GET
    @Path("/visit-caller")
    public int visitCaller(@Context HttpServletRequest request) {
        request.getSession(true);
        return caller.visit();
    }

    /**
     * Invokes once the request-scoped agent whose sub-agent is session-scoped.
     *
     * @param request the HTTP request
     * @return the visits counted for the request
     */
    @GET
    @Path("/visit-from-request")
    public int visitFromRequest(@Context HttpServletRequest request) {
        request.getSession(true);
        return requestAgent.visit();
    }

    /**
     * Invokes once the application-scoped agent whose sub-agent is session-scoped.
     *
     * @param request the HTTP request
     * @return the visits counted for the invocation
     */
    @GET
    @Path("/visit-from-shared")
    public int visitFromShared(@Context HttpServletRequest request) {
        request.getSession(true);
        return sharedAgent.visit();
    }

    /**
     * Invokes once the session-scoped agent without a chat memory.
     *
     * @param request the HTTP request
     * @return the visits counted for the session
     */
    @GET
    @Path("/count")
    public int count(@Context HttpServletRequest request) {
        request.getSession(true);
        return counter.visit();
    }

    /**
     * Ends the session of the request.
     *
     * @param request the HTTP request
     * @return whether the request had a session
     */
    @GET
    @Path("/end")
    public boolean end(@Context HttpServletRequest request) {
        if (request.getSession(false) == null) {
            return false;
        }
        request.getSession(false).invalidate();
        return true;
    }
}
