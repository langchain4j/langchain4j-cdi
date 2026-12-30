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

/** An agent whose model has an input guardrail, named by its class. */
@Agent
@WorkflowScoped
@LlmSettings(chatModelName = "agent-suite-model", inputGuardrails = NoSecretsInputGuardrail.class)
public class GuardedAgent {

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
    public GuardedAgent() {}

    @Trigger
    void start(@Observes Request request) {}

    @Action
    void ask(Request request, LargeLanguageModel model) {
        journal.add(request.id(), model.query("say {}", request.text()));
    }

    @OnException
    void refused(LLMException failure, Request request) {
        journal.add(request.id(), "refused");
    }
}
