package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

/**
 * The event that triggers {@link ToolingAgent}.
 *
 * @param text what to ask the model
 */
public record ToolRequest(String text) {}
