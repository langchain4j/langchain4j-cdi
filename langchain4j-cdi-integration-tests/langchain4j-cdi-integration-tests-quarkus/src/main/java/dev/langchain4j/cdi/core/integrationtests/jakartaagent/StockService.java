package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import jakarta.enterprise.context.ApplicationScoped;

/** A bean that nothing injects: {@link ToolingAgent} takes it as a parameter of a phase. */
@ApplicationScoped
public class StockService {

    /** Creates a new instance. */
    public StockService() {}

    /**
     * Says whether an item is in stock.
     *
     * @return the label of the stock
     */
    public String label() {
        return "in stock";
    }
}
