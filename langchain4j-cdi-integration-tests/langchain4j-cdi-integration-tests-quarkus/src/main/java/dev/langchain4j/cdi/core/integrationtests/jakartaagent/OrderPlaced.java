package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

/**
 * The event that triggers {@link OrderAgent}.
 *
 * @param item what is ordered
 * @param quantity how many
 */
public record OrderPlaced(String item, int quantity) {}
