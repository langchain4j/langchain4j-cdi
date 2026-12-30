package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** The agent {@link OuterAgent} triggers from one of its phases. */
@Agent
@WorkflowScoped
public class InnerAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text what the outer agent passed
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    @Inject
    WorkflowNotes notes;

    /** Creates a new instance. */
    public InnerAgent() {}

    @Trigger
    void start(@Observes Request request) {
        journal.add(request.id(), "inner sees [" + notes.all() + "]");
        notes.add("inner " + request.text());
    }
}
