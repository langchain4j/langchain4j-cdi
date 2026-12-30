package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import dev.langchain4j.cdi.agenticai.LlmSettings;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/** An agent whose model has a chat model and a tool of its own, and whose action takes a bean as a parameter. */
@Agent
@LlmSettings(chatModelName = "tool-guardrail-model", systemMessage = "You use the tool.", tools = ShoutTool.class)
public class ToolingAgent {

    @Inject
    OrderJournal journal;

    /** Creates a new instance. */
    public ToolingAgent() {}

    @Trigger
    void onRequest(@Observes ToolRequest request) {}

    @Action
    String ask(ToolRequest request, LargeLanguageModel llm, StockService stock) {
        return stock.label() + " " + llm.query(request.text());
    }

    @Outcome
    void done(String answer) {
        journal.add(answer);
    }
}
