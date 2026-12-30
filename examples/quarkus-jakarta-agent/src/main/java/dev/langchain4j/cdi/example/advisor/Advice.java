package dev.langchain4j.cdi.example.advisor;

/**
 * What the model recommends for an {@link Inquiry}.
 *
 * @param text the recommendation
 */
public record Advice(String text) {}
