package dev.langchain4j.cdi.example.advisor;

/**
 * What a customer asks the rental desk: the CDI event that starts the workflow of {@link RentalAdvisorAgent}.
 *
 * @param id identifies the inquiry, for the code that fired the event to find the advice
 * @param need what the customer needs a car for
 */
public record Inquiry(String id, String need) {}
