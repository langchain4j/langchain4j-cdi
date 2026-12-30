package dev.langchain4j.cdi.integrationtests.agentsuite;

/**
 * The event of {@link AnyAlertAgent} and, with the qualifier {@link Urgent}, of {@link UrgentAgent}.
 *
 * @param id the id the journal keeps the entries under
 * @param text what the alert is about
 */
public record Alert(String id, String text) {}
