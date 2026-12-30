package dev.langchain4j.cdi.example.advisor;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Where the agent leaves its advice. The agent lives for one workflow; this bean lives with the application, so the
 * code that fired the event finds the advice here once the workflow is over.
 */
@ApplicationScoped
public class AdviceBoard {

    private final Map<String, String> advices = new ConcurrentHashMap<>();

    /**
     * Leaves the advice for an inquiry.
     *
     * @param inquiryId the inquiry
     * @param advice the advice
     */
    public void publish(String inquiryId, String advice) {
        advices.put(inquiryId, advice);
    }

    /**
     * Takes the advice for an inquiry away.
     *
     * @param inquiryId the inquiry
     * @return the advice, {@code null} when the workflow produced none
     */
    public String take(String inquiryId) {
        return advices.remove(inquiryId);
    }
}
