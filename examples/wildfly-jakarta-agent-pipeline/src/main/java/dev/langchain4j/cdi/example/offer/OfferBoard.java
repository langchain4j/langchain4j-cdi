package dev.langchain4j.cdi.example.offer;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the agent leaves its offer. The agent lives for one workflow; this bean lives with the application, so the code
 * that fired the event finds the offer here once the workflow is over.
 */
@ApplicationScoped
public class OfferBoard {

    private final Map<String, String> offers = new ConcurrentHashMap<>();

    /**
     * Leaves the offer for a request.
     *
     * @param requestId the request
     * @param offer the offer
     */
    public void publish(String requestId, String offer) {
        offers.put(requestId, offer);
    }

    /**
     * Takes the offer for a request away.
     *
     * @param requestId the request
     * @return the offer, {@code null} when the workflow produced none
     */
    public String take(String requestId) {
        return offers.remove(requestId);
    }
}
