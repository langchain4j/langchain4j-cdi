package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Result;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** A decision that returns a {@code Result}: its details go to the later phases, and a failure stops the workflow. */
@Agent
@WorkflowScoped
public class ResultAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text what to quote, nothing for a failed result
     */
    public record Request(String id, String text) {}

    /**
     * The details of the result.
     *
     * @param amount the length of the text
     */
    public record Quote(int amount) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public ResultAgent() {}

    @Trigger
    void start(@Observes Request request) {
        journal.add(request.id(), "trigger");
    }

    @Decision(order = 1)
    Result quote(Request request) {
        return request.text().isEmpty()
                ? new Result(false, null)
                : new Result(true, new Quote(request.text().length()));
    }

    @Action(order = 2)
    void use(Request request, Quote quote, Result result) {
        journal.add(request.id(), "quote " + quote.amount() + " " + result.success());
    }

    @Outcome
    void end(Request request) {
        journal.add(request.id(), "outcome");
    }
}
