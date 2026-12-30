package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.inject.Inject;

/** An agent whose trigger takes asynchronous events. Its action fails when the text of the event is {@code bad}. */
@Agent
@WorkflowScoped
public class AsyncAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text {@code bad} for a failure
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public AsyncAgent() {}

    @Trigger
    void start(@ObservesAsync Request request) {
        journal.add(request.id(), "async " + request.text());
    }

    @Action
    void act(Request request) {
        if ("bad".equals(request.text())) {
            throw new IllegalArgumentException("refused");
        }
        journal.add(request.id(), "action");
    }
}
