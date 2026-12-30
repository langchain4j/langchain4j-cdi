package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;

/**
 * An agent whose action takes a bean of the application by its qualifier, and another one through an {@code Instance}:
 * both are looked up, the first one is also checked when the application is deployed.
 */
@Agent
@WorkflowScoped
public class QualifiedAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text the text to stamp and to sign
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public QualifiedAgent() {}

    @Trigger
    void start(@Observes Request request) {}

    @Action
    void act(Request request, @Urgent UrgentDesk desk, Instance<Clerk> clerks) {
        journal.add(request.id(), clerks.get().sign(desk.stamp(request.text())));
    }
}
