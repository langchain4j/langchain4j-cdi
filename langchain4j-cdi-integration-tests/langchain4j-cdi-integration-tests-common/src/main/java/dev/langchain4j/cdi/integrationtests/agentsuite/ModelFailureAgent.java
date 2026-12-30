package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.cdi.agenticai.LlmSettings;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LLMException;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** Asks a model that fails, and handles the {@code LLMException}. */
@Agent
@WorkflowScoped
@LlmSettings(chatModelName = "agent-suite-model")
public class ModelFailureAgent {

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
    public ModelFailureAgent() {}

    @Trigger
    void start(@Observes Request request) {}

    @Action(order = 1)
    void ask(Request request, LargeLanguageModel model) {
        journal.add(request.id(), model.query("[fail] now"));
    }

    @Action(order = 2)
    void after(Request request) {
        journal.add(request.id(), "after");
    }

    @OnException
    void failed(LLMException failure, Request request) {
        journal.add(request.id(), "handled " + failure.getClass().getSimpleName());
    }
}
