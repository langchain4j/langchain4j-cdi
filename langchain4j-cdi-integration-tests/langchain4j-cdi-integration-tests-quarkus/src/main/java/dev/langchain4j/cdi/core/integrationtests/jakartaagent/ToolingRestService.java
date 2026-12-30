package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.ObserverException;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;

/** Fires the event of {@link ToolingAgent}. */
@Path("/jakarta-agent-tool")
@ApplicationScoped
@Produces(MediaType.TEXT_PLAIN)
public class ToolingRestService {

    @Inject
    Event<ToolRequest> requests;

    @Inject
    OrderJournal journal;

    /** Creates a new instance. */
    public ToolingRestService() {}

    /**
     * Fires the event of the agent.
     *
     * @param text what to ask the model
     * @return what the tool and the phases did, or the failure of the workflow
     */
    @GET
    public String ask(@QueryParam("text") String text) {
        journal.drain();
        try {
            requests.fire(new ToolRequest(text));
        } catch (ObserverException e) {
            return "failed " + e.getCause();
        }
        return journal.drain();
    }
}
