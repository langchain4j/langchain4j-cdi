package dev.langchain4j.cdi.example.offer;

/**
 * A customer who describes a trip and wants an offer: the CDI event that starts the workflow of {@link TripOfferAgent}.
 *
 * @param id identifies the request, for the code that fired the event to find the offer
 * @param trip the trip, in the words of the customer
 */
public record TripRequest(String id, String trip) {}
