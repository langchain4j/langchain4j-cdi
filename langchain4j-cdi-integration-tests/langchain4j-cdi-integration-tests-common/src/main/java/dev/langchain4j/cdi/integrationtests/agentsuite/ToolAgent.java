package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.cdi.agenticai.LlmSettings;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** An agent whose model has a tool, named by its class, and whose outcome takes a bean as a parameter. */
@Agent
@WorkflowScoped
@LlmSettings(chatModelName = "agent-suite-model", tools = LookupTool.class)
public class ToolAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text one word, the reference of a ticket
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public ToolAgent() {}

    @Trigger
    void start(@Observes Request request) {}

    @Action
    String ask(Request request, LargeLanguageModel model) {
        return model.query("[tool] {}", request.text());
    }

    @Outcome
    void end(Request request, String answer, Clerk clerk) {
        journal.add(request.id(), clerk.sign(answer));
    }
}
