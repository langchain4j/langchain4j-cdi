package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** Triggered by the alerts that are qualified as urgent only. */
@Agent
@WorkflowScoped
public class UrgentAgent {

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public UrgentAgent() {}

    @Trigger
    void start(@Observes @Urgent Alert alert) {
        journal.add(alert.id(), "urgent " + alert.text());
    }
}
