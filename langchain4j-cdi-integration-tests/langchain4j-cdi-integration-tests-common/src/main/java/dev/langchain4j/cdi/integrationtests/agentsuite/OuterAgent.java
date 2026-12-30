package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** An agent whose action fires the event of {@link InnerAgent}: a workflow inside a workflow. */
@Agent
@WorkflowScoped
public class OuterAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text passed to the inner agent
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    @Inject
    WorkflowNotes notes;

    @Inject
    Event<InnerAgent.Request> inner;

    /** Creates a new instance. */
    public OuterAgent() {}

    @Trigger
    void start(@Observes Request request) {
        notes.add("outer");
        journal.add(request.id(), "outer start");
    }

    @Action
    void call(Request request) {
        inner.fire(new InnerAgent.Request(request.id(), request.text()));
        journal.add(request.id(), "outer sees [" + notes.all() + "]");
    }
}
