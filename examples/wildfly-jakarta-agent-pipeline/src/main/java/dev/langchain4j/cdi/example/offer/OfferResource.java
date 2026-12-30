package dev.langchain4j.cdi.example.offer;

import dev.langchain4j.agentic.agent.AgentInvocationException;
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

/** Fires the event that starts {@link TripOfferAgent}, and answers with the offer the agent left. */
@Path("/offer")
@ApplicationScoped
public class OfferResource {

    @Inject
    Event<TripRequest> requests;

    @Inject
    OfferBoard board;

    /**
     * Asks for the offer of a car.
     *
     * @param trip the trip of the customer
     * @return the offer; 400 when no trip was given, 503 when the LangChain4j agents failed
     */
    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.TEXT_PLAIN)
    public Response offer(String trip) {
        TripRequest request = new TripRequest(UUID.randomUUID().toString(), trip == null ? "" : trip.strip());
        try {
            // The workflow runs on this thread, and is over when fire returns
            requests.fire(request);
        } catch (ObserverException e) {
            // The agents of LangChain4j have their own exception, not the LLMException of the specification
            if (e.getCause() instanceof AgentInvocationException) {
                return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                        .entity("The offer could not be prepared. Is Ollama running? "
                                + e.getCause().getMessage())
                        .build();
            }
            throw e;
        }
        String offer = board.take(request.id());
        if (offer == null) {
            return Response.status(Response.Status.BAD_REQUEST)
                    .entity("Describe your trip in a few sentences.")
                    .build();
        }
        return Response.ok(offer).build();
    }
}
