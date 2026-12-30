package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

/**
 * The event that triggers {@link LaterAgent}, fired asynchronously.
 *
 * @param item what is ordered
 */
public record LaterOrder(String item) {}
