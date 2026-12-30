package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * The phases of a workflow, declared in another order than the one their {@code order} gives. The decision stops the
 * workflow when the text of the event is {@code stop}.
 */
@Agent(description = "Puts a text in upper case")
@WorkflowScoped
public class PhasesAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text what to work on
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public PhasesAgent() {}

    @Outcome
    void end(Request request, String upper) {
        journal.add(request.id(), "outcome " + upper);
    }

    @Action(order = 30)
    String third(Request request) {
        journal.add(request.id(), "third");
        return request.text().toUpperCase();
    }

    @Decision(order = 20)
    boolean second(Request request) {
        journal.add(request.id(), "second");
        return !"stop".equals(request.text());
    }

    @Action(order = 10)
    void first(Request request) {
        journal.add(request.id(), "first");
    }

    @Trigger
    void start(@Observes Request request) {
        journal.add(request.id(), "trigger");
    }
}
