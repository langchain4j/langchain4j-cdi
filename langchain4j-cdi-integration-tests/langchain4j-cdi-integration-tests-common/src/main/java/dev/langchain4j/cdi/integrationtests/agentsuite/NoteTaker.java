package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** A bean of the application that writes in the notes of the workflow that calls it. */
@ApplicationScoped
public class NoteTaker {

    @Inject
    WorkflowNotes notes;

    /** Creates a new instance. */
    public NoteTaker() {}

    /**
     * Adds a note to the notes of the current workflow.
     *
     * @param note the note
     */
    public void note(String note) {
        notes.add(note);
    }
}
