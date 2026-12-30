package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.WorkflowFailedException;
import dev.langchain4j.cdi.agenticai.WorkflowState;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.ObserverException;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/** Starts the agents of the scenarios and answers with what the journal holds for the event. */
@Path("/agent-suite")
@ApplicationScoped
@Produces(MediaType.TEXT_PLAIN)
public class AgentSuiteRestService {

    @Inject
    Event<Object> events;

    @Inject
    AgentJournal journal;

    @Inject
    AgentRunner agents;

    @Inject
    PhasesSequence sequence;

    @Inject
    NoteTaker noteTaker;

    /** Creates a new instance. */
    public AgentSuiteRestService() {}

    /**
     * Fires the event of a scenario. The workflow runs on the thread of the request, and is over when this returns.
     *
     * @param scenario the name of the scenario
     * @param text the text of the event
     * @return the entries of the journal, then {@code failed}, the class and the message of the exception of the phase
     *     when the workflow failed
     */
    @GET
    @Path("/fire/{scenario}")
    public String fire(@PathParam("scenario") String scenario, @QueryParam("text") @DefaultValue("") String text) {
        String id = UUID.randomUUID().toString();
        try {
            fire(scenario, id, text);
        } catch (ObserverException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            journal.add(id, "failed " + cause.getClass().getSimpleName() + " " + cause.getMessage());
        }
        return journal.take(id);
    }

    private void fire(String scenario, String id, String text) {
        switch (scenario) {
            case "phases" -> events.fire(new PhasesAgent.Request(id, text));
            case "result" -> events.fire(new ResultAgent.Request(id, text));
            case "failing" -> events.fire(new FailingAgent.Request(id, text));
            case "alert" -> events.fire(new Alert(id, text));
            case "urgent-alert" -> events.select(Urgent.Literal.INSTANCE).fire(new Alert(id, text));
            case "scoped" -> events.fire(new ScopedAgent.Request(id, text));
            case "nested" -> events.fire(new OuterAgent.Request(id, text));
            case "concurrent" -> events.fire(new ConcurrentAgent.Request(id, text));
            case "model" -> events.fire(new ModelAgent.Request(id, text));
            case "model-failure" -> events.fire(new ModelFailureAgent.Request(id, text));
            case "guarded" -> events.fire(new GuardedAgent.Request(id, text));
            case "traced" -> events.fire(new TracedAgent.Request(id, text));
            case "tool" -> events.fire(new ToolAgent.Request(id, text));
            case "plain" -> events.fire(new PlainAgent.Request(id, text));
            case "qualified" -> events.fire(new QualifiedAgent.Request(id, text));
            default -> throw new NotFoundException("No scenario " + scenario);
        }
    }

    /**
     * Fires the asynchronous event of {@link AsyncAgent} and waits for its workflow.
     *
     * @param text the text of the event
     * @return the entries of the journal, then {@code failed} and the message of the exception of the phase when the
     *     workflow failed
     * @throws Exception when the workflow does not end in time
     */
    @GET
    @Path("/async")
    public String async(@QueryParam("text") @DefaultValue("") String text) throws Exception {
        String id = UUID.randomUUID().toString();
        try {
            events.fireAsync(new AsyncAgent.Request(id, text))
                    .toCompletableFuture()
                    .get(10, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            String phaseFailure = phaseFailure(e, new HashSet<>());
            // Without the exception of the phase, say what failed instead: the workflow did not get that far
            journal.add(id, "failed " + (phaseFailure == null ? chain(e) : phaseFailure));
        }
        return journal.take(id);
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

    private static String chain(Throwable thrown) {
        StringBuilder chain = new StringBuilder();
        Set<Throwable> seen = new HashSet<>();
        for (Throwable next = thrown; next != null && seen.add(next); next = next.getCause()) {
            chain.append(next.getClass().getName())
                    .append(": ")
                    .append(next.getMessage())
                    .append(" / ");
            for (Throwable suppressed : next.getSuppressed()) {
                chain.append("suppressed ")
                        .append(suppressed.getClass().getName())
                        .append(": ")
                        .append(suppressed.getMessage())
                        .append(" / ");
            }
        }
        return chain.toString().replace(',', ';');
    }

    /**
     * Runs {@link PhasesAgent} without an event.
     *
     * @param text the text of the event
     * @return the status of the workflow, then the text a phase returned or {@code nothing}
     */
    @GET
    @Path("/runner")
    public String runner(@QueryParam("text") @DefaultValue("") String text) {
        String id = UUID.randomUUID().toString();
        WorkflowState state = agents.run(PhasesAgent.class, new PhasesAgent.Request(id, text));
        journal.take(id);
        return state.status() + " " + state.lastResult(String.class).orElse("nothing");
    }

    /**
     * Runs {@link FailingAgent} without an event.
     *
     * @param text the text of the event
     * @return the status of the workflow, or {@code failed}, the status the exception gives and the exception of the
     *     phase
     */
    @GET
    @Path("/runner-failing")
    public String runnerFailing(@QueryParam("text") @DefaultValue("") String text) {
        String id = UUID.randomUUID().toString();
        try {
            return String.valueOf(agents.run(FailingAgent.class, new FailingAgent.Request(id, text))
                    .status());
        } catch (WorkflowFailedException e) {
            Throwable failure = e.failure();
            return "failed " + e.state().map(WorkflowState::status).orElse(null) + " "
                    + failure.getClass().getSimpleName() + " " + failure.getMessage();
        } finally {
            journal.take(id);
        }
    }

    /**
     * Runs {@link PhasesAgent} as the step of a LangChain4j sequence.
     *
     * @param text the text of the event
     * @return what the sequence returned, {@code null} as a text when it returned nothing
     */
    @GET
    @Path("/sequence")
    public String sequence(@QueryParam("text") @DefaultValue("") String text) {
        String id = UUID.randomUUID().toString();
        String output = sequence.run(new PhasesAgent.Request(id, text));
        journal.take(id);
        return String.valueOf(output);
    }

    /**
     * Says whether workflows of {@link ConcurrentAgent} ran at the same time.
     *
     * @return the highest number of its workflows that were running together
     */
    @GET
    @Path("/concurrent-peak")
    public String concurrentPeak() {
        return String.valueOf(ConcurrentAgent.peak());
    }

    /**
     * Uses a bean of the workflow when no workflow runs.
     *
     * @return {@code inactive} when the container refuses, as it should
     */
    @GET
    @Path("/outside")
    public String outside() {
        try {
            noteTaker.note("outside");
            return "active";
        } catch (ContextNotActiveException e) {
            return "inactive";
        }
    }
}
