package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.ObserverException;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/** Runs {@link OrderAgent} the three ways an application can: an event, the {@link AgentRunner}, a topology. */
@Path("/jakarta-agent")
@ApplicationScoped
@Produces(MediaType.TEXT_PLAIN)
public class OrderRestService {

    @Inject
    Event<OrderPlaced> orders;

    @Inject
    OrderJournal journal;

    @Inject
    AgentRunner agents;

    @Inject
    OrderSequence sequence;

    @Inject
    Event<LaterOrder> laterOrders;

    /** Creates a new instance. */
    public OrderRestService() {}

    /**
     * Fires the event of the agent.
     *
     * @param item what is ordered
     * @param quantity how many
     * @return what the phases did, then the failure of the workflow if it had one
     */
    @GET
    @Path("/fire")
    public String fire(@QueryParam("item") String item, @QueryParam("quantity") int quantity) {
        journal.drain();
        String failure = "";
        try {
            orders.fire(new OrderPlaced(item, quantity));
        } catch (ObserverException e) {
            failure = ",failed " + e.getCause().getClass().getSimpleName() + " "
                    + e.getCause().getMessage();
        }
        return journal.drain() + failure;
    }

    /**
     * Runs the agent without an event.
     *
     * @param item what is ordered
     * @param quantity how many
     * @return the status of the workflow and what it produced
     */
    @GET
    @Path("/run")
    public String run(@QueryParam("item") String item, @QueryParam("quantity") int quantity) {
        journal.drain();
        WorkflowState state = agents.run(OrderAgent.class, new OrderPlaced(item, quantity));
        journal.drain();
        return state.status() + " "
                + state.lastResult(OrderPriced.class)
                        .map(priced -> String.valueOf(priced.total()))
                        .orElse("nothing");
    }

    /**
     * Runs the agent as a step of a sequence.
     *
     * @param item what is ordered
     * @param quantity how many
     * @return the total the agent computed
     */
    @GET
    @Path("/sequence")
    public String sequence(@QueryParam("item") String item, @QueryParam("quantity") int quantity) {
        journal.drain();
        OrderPriced priced = sequence.run(new OrderPlaced(item, quantity));
        journal.drain();
        return priced.item() + " " + priced.total();
    }

    /**
     * Fires the asynchronous event of {@link LaterAgent} and waits for its workflow.
     *
     * @param item what is ordered
     * @return what the phases did, then the failure of the workflow if it had one
     * @throws Exception when the workflow does not end in time
     */
    @GET
    @Path("/later")
    public String later(@QueryParam("item") String item) throws Exception {
        journal.drain();
        String failure = "";
        try {
            laterOrders
                    .fireAsync(new LaterOrder(item == null ? "" : item))
                    .toCompletableFuture()
                    .get(10, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            failure = ",failed " + phaseFailure(e, new HashSet<>());
        }
        return journal.drain() + failure;
    }

    /** The exception of the phase is among the causes and the suppressed exceptions of what the container reports. */
    private static String phaseFailure(Throwable thrown, Set<Throwable> seen) {
        if (thrown == null || !seen.add(thrown)) {
            return null;
        }
        if (thrown instanceof IllegalArgumentException) {
            return thrown.getMessage();
        }
        String found = phaseFailure(thrown.getCause(), seen);
        for (Throwable suppressed : thrown.getSuppressed()) {
            if (found == null) {
                found = phaseFailure(suppressed, seen);
            }
        }
        return found;
    }
}
