package dev.langchain4j.cdi.example.advisor;

import jakarta.ai.agent.LLMException;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.ObserverException;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.UUID;

/** Fires the event that starts the agent, and answers with the advice the agent left. */
@Path("/advice")
@ApplicationScoped
public class AdviceResource {

    @Inject
    Event<Inquiry> inquiries;

    @Inject
    AdviceBoard board;

    /**
     * Asks the agent which car to rent.
     *
     * @param need what the customer needs a car for
     * @return the advice; 400 when nothing was asked, 503 when the model cannot be reached
     */
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response advise(String need) {
        Inquiry inquiry = new Inquiry(UUID.randomUUID().toString(), need == null ? "" : need.strip());
        try {
            // The workflow runs on this thread, and is over when fire returns
            inquiries.fire(inquiry);
        } catch (ObserverException e) {
            // A phase failed and no @OnException method of the agent took the exception
            if (e.getCause() instanceof LLMException) {
                return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                        .entity("The model cannot be reached. Is Ollama running? "
                                + e.getCause().getMessage())
                        .build();
            }
            throw e;
        }
        String advice = board.take(inquiry.id());
        if (advice == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Tell us in a few words what you need the car for.")
                    .build();
        }
        return Response.ok(advice).build();
    }
}
