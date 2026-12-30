package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** Writes in the notes of its workflow, directly and through a bean of the application. */
@Agent
@WorkflowScoped
public class ScopedAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text what to note
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    @Inject
    WorkflowNotes notes;

    @Inject
    NoteTaker noteTaker;

    /** Creates a new instance. */
    public ScopedAgent() {}

    @Trigger
    void start(@Observes Request request) {
        notes.owner(request.id());
        notes.add("trigger " + request.text());
    }

    @Action
    void act(Request request) {
        noteTaker.note("action");
    }

    @Outcome
    void end(Request request) {
        journal.add(request.id(), notes.all());
    }
}
