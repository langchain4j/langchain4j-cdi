package dev.langchain4j.cdi.integrationtests.jakartaagent;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.PreDestroy;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;

/**
 * A Jakarta Agentic AI agent. It has no name: the extension gives it the name {@code orderAgent}. It declares its
 * scope, which {@link LaterAgent} does not.
 */
@Agent(description = "Prices an order")
@WorkflowScoped
public class OrderAgent {

    @Inject
    OrderJournal journal;

    private int phases;

    /** Creates a new instance. */
    public OrderAgent() {}

    @Trigger
    void onOrder(@Observes OrderPlaced order) {
        phases++;
        journal.add("received " + order.item());
    }

    @Decision
    boolean inStock(OrderPlaced order) {
        phases++;
        if (order.quantity() < 0) {
            throw new IllegalStateException("negative");
        }
        return order.quantity() <= 100;
    }

    @Action
    OrderPriced price(OrderPlaced order, LargeLanguageModel llm) {
        phases++;
        if (order.quantity() == 0) {
            throw new IllegalArgumentException("nothing ordered");
        }
        String note = llm.query("A word about {}", order.item());
        return new OrderPriced(order.item(), order.quantity() * 3, note);
    }

    @Outcome
    void done(OrderPriced priced) {
        phases++;
        journal.add("priced " + priced.total() + " " + priced.note());
    }

    @OnException
    void negative(IllegalStateException e) {
        journal.add("handled " + e.getMessage());
    }

    @PreDestroy
    void finished() {
        // One instance for the whole workflow
        journal.add("phases " + phases);
    }
}
