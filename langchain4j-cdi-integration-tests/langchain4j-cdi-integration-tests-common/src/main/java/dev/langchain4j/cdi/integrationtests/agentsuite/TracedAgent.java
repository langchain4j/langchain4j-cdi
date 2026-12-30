package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** An agent with an interceptor on its trigger and on its action, none on its outcome. */
@Agent
@WorkflowScoped
public class TracedAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text not used
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public TracedAgent() {}

    @Trigger
    @Traced
    void start(@Observes Request request) {
        journal.add(request.id(), "trigger");
    }

    @Action
    @Traced
    void act(Request request) {
        journal.add(request.id(), "action");
    }

    @Outcome
    void end(Request request) {
        journal.add(request.id(), "outcome");
    }
}
