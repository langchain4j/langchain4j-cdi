package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentJournal;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;

/** Starts {@link ValidatedAgent}. */
@Path("/agent-suite-ee")
@ApplicationScoped
@Produces(MediaType.TEXT_PLAIN)
public class ValidatedRestService {

    @Inject
    Event<ValidatedAgent.Request> requests;

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public ValidatedRestService() {}

    /**
     * Fires the event of the agent.
     *
     * @param text the text of the event
     * @return the entries of the journal
     */
    @GET
    @Path("/validated")
    public String validated(@QueryParam("text") @DefaultValue("") String text) {
        String id = UUID.randomUUID().toString();
        requests.fire(new ValidatedAgent.Request(id, text));
        return journal.take(id);
    }
}
