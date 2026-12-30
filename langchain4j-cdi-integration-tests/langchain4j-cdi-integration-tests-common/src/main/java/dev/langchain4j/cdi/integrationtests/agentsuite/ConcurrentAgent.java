package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.cdi.agenticai.LlmSettings;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Keeps the text of its event in a field, waits for another workflow of this agent to be running, then says what the
 * field holds and asks the model: workflows that run at the same time have each their instance and their conversation.
 */
@Agent
@WorkflowScoped
@LlmSettings(chatModelName = "agent-suite-model")
public class ConcurrentAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text what the agent keeps
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    private static final AtomicInteger RUNNING = new AtomicInteger();
    private static final AtomicInteger PEAK = new AtomicInteger();

    private String kept;

    /** Creates a new instance. */
    public ConcurrentAgent() {}

    /**
     * Says how many workflows of this agent ran at the same time at most, since the application started.
     *
     * @return the highest number of workflows that were running together
     */
    public static int peak() {
        return PEAK.get();
    }

    @Trigger
    void start(@Observes Request request) {
        kept = request.text();
        PEAK.accumulateAndGet(RUNNING.incrementAndGet(), Math::max);
    }

    @Decision(order = 1)
    boolean pause(Request request) throws InterruptedException {
        // Until another workflow has started, so that two of them are in their phases together
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (PEAK.get() < 2 && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        Thread.sleep(40);
        return true;
    }

    @Action(order = 2)
    void act(Request request, LargeLanguageModel model) {
        journal.add(request.id(), kept + "=" + request.text() + " " + model.query("echo {}", request.text()));
    }

    @PreDestroy
    void ended() {
        RUNNING.decrementAndGet();
    }
}
