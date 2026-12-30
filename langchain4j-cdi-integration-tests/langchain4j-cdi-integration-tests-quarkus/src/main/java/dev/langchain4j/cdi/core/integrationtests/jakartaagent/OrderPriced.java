package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

/**
 * What {@link OrderAgent} produces.
 *
 * @param item what is ordered
 * @param total the price of the order
 * @param note what the model said about it
 */
public record OrderPriced(String item, int total, String note) {}
