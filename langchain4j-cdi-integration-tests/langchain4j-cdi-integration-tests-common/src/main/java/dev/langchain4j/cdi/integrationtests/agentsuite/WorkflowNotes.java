package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;
import java.util.ArrayList;
import java.util.List;

/** A bean of the workflow: one instance for all the phases of a workflow and the beans they call, none outside. */
@WorkflowScoped
public class WorkflowNotes {

    private final List<String> notes = new ArrayList<>();
    private String owner;

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public WorkflowNotes() {}

    /**
     * Says which event the notes belong to: their destruction is then written in the journal.
     *
     * @param id the id of the event
     */
    public void owner(String id) {
        this.owner = id;
    }

    /**
     * Adds a note.
     *
     * @param note the note
     */
    public void add(String note) {
        notes.add(note);
    }

    /**
     * Gives the notes.
     *
     * @return the notes of this workflow, separated by {@code +}
     */
    public String all() {
        return String.join("+", notes);
    }

    @PreDestroy
    void destroyed() {
        if (owner != null) {
            journal.add(owner, "notes destroyed");
        }
    }
}
