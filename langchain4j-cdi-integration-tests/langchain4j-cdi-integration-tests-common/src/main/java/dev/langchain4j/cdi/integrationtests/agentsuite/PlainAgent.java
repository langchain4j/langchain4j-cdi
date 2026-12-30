package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** An agent without settings: its model is the one the configuration of the application names. */
@Agent
@WorkflowScoped
public class PlainAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text what to say to the model
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public PlainAgent() {}

    @Trigger
    void start(@Observes Request request) {}

    @Action
    void ask(Request request, LargeLanguageModel model) {
        journal.add(request.id(), model.query("hello {}", request.text()));
    }
}
