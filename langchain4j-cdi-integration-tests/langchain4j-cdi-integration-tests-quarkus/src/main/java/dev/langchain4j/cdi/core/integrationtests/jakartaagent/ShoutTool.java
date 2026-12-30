package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import dev.langchain4j.agent.tool.Tool;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** A tool that nothing injects: {@link ToolingAgent} names its class in {@code @LlmSettings}. */
@ApplicationScoped
public class ShoutTool {

    @Inject
    OrderJournal journal;

    /** Creates a new instance. */
    public ShoutTool() {}

    /**
     * Shouts a text.
     *
     * @param text the text
     * @return the text, shouted
     */
    @Tool("Shouts a text")
    public String shout(String text) {
        // The journal is injected: this instance is the bean, not an object made with the constructor
        journal.add("tool ran");
        return "tool:" + text;
    }
}
