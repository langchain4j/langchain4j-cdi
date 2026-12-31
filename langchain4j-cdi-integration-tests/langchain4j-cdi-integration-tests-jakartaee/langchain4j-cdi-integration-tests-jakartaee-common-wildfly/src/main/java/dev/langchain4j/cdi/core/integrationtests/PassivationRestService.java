package dev.langchain4j.cdi.core.integrationtests;

import jakarta.inject.Inject;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionActivationListener;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import java.io.Serializable;
import java.util.concurrent.atomic.AtomicInteger;

/** JAX-RS endpoint testing what a session keeps when the server passivates it. */
@Path("/passivation")
@Produces(MediaType.TEXT_PLAIN)
public class PassivationRestService {

    private static final AtomicInteger ACTIVATIONS = new AtomicInteger();

    @Inject
    SessionCounterAgentService agent;

    @Inject
    SessionChatAiService aiService;

    /** Creates a new instance. */
    public PassivationRestService() {}

    /**
     * Counts a visit in an attribute of the session.
     *
     * @param request the HTTP request
     * @return the visits the attribute counted
     */
    @GET
    @Path("/attribute")
    public int attribute(@Context HttpServletRequest request) {
        HttpSession session = request.getSession(true);
        VisitCount count = (VisitCount) session.getAttribute("count");
        if (count == null) {
            count = new VisitCount();
        }
        count.visits++;
        session.setAttribute("count", count);
        return count.visits;
    }

    /**
     * Counts a visit in an attribute of the session and in the agentic scope of a session-scoped agent.
     *
     * @param request the HTTP request
     * @return the visits the attribute counted, then those of the agent
     */
    @GET
    @Path("/agent")
    public String agent(@Context HttpServletRequest request) {
        return attribute(request) + "," + agent.visit();
    }

    /**
     * Counts a visit in an attribute of the session and in the chat memory of a session-scoped AI service.
     *
     * @param request the HTTP request
     * @return the visits the attribute counted, then what the model was sent
     */
    @GET
    @Path("/ai-service")
    public String aiService(@Context HttpServletRequest request) {
        return attribute(request) + "," + aiService.chat("hello");
    }

    /**
     * Makes the session expire soon.
     *
     * @param request the HTTP request
     * @return the seconds the session has left when it is not used
     */
    @GET
    @Path("/expire-soon")
    public int expireSoon(@Context HttpServletRequest request) {
        request.getSession(false).setMaxInactiveInterval(3);
        return 3;
    }

    /** @return how many times the server activated a passivated session */
    @GET
    @Path("/activations")
    public int activations() {
        return ACTIVATIONS.get();
    }

    /** Session attribute that can be passivated. */
    public static class VisitCount implements Serializable, HttpSessionActivationListener {

        private static final long serialVersionUID = 1L;

        private int visits;

        /** Creates a new instance. */
        public VisitCount() {}

        @Override
        public void sessionDidActivate(HttpSessionEvent event) {
            ACTIVATIONS.incrementAndGet();
        }
    }
}
