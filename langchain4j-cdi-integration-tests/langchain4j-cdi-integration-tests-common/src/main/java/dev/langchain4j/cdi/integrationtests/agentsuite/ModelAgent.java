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

/** Asks its model twice in one workflow, then for an object: a chat model and a system message of its own. */
@Agent
@WorkflowScoped
@LlmSettings(chatModelName = "agent-suite-model", systemMessage = "You are terse.")
public class ModelAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text one word, what to ask about
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public ModelAgent() {}

    @Trigger
    void start(@Observes Request request) {}

    @Action(order = 1)
    void twice(Request request, LargeLanguageModel model) {
        journal.add(request.id(), model.query("first {}", request.text()));
        journal.add(request.id(), model.query("second {}", request.text()));
    }

    @Action(order = 2)
    Triage triage(Request request, LargeLanguageModel model) {
        return model.query("[json] {}", Triage.class, request.text());
    }

    @Outcome
    void end(Request request, Triage triage) {
        journal.add(request.id(), "triage " + triage.team + " " + triage.priority);
    }
}
