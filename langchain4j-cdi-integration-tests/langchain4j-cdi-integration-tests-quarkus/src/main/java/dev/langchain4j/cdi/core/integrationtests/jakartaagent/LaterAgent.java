package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.inject.Inject;

/** An agent whose trigger observes asynchronous events: its workflow runs on the thread that notifies it. */
@Agent
public class LaterAgent {

    @Inject
    OrderJournal journal;

    /** Creates a new instance. */
    public LaterAgent() {}

    @Trigger
    void onLater(@ObservesAsync LaterOrder order) {
        journal.add("later " + order.item());
    }

    @Action
    void check(LaterOrder order) {
        if (order.item().isEmpty()) {
            throw new IllegalArgumentException("no item");
        }
    }
}
