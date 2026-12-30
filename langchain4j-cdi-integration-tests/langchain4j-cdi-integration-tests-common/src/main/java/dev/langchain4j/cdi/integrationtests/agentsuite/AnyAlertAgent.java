package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** Triggered by every alert, qualified or not. */
@Agent
@WorkflowScoped
public class AnyAlertAgent {

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public AnyAlertAgent() {}

    @Trigger
    void start(@Observes Alert alert) {
        journal.add(alert.id(), "any " + alert.text());
    }
}
