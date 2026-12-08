package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.cdi.spi.RegisterConditionalAgent;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

/** Tests the {@code conditionNames} attribute of {@link RegisterConditionalAgent}. */
class ConditionalAgentRoutingTest {

    public static class FaqAgent {

        @Agent(outputKey = "answer")
        public String answer() {
            return "faq";
        }
    }

    public static class BookingAgent {

        @Agent(outputKey = "answer")
        public String answer() {
            return "booking";
        }
    }

    public static class FallbackAgent {

        @Agent(outputKey = "answer")
        public String answer() {
            return "fallback";
        }
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            outputKey = "answer",
            subAgentNames = {"faqAgent", "bookingAgent"},
            conditionNames = {"isFaq", "isBooking"},
            conditionDescriptions = {"the request is a question", "the request is a booking"})
    interface Router {

        String route(@V("kind") String kind);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            outputKey = "answer",
            subAgentNames = {"faqAgent", "bookingAgent", "fallbackAgent"},
            conditionNames = {"isFaq", "isBooking", ""})
    interface RouterWithUnconditionalAgent {

        String route(@V("kind") String kind);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            subAgentNames = {"faqAgent", "bookingAgent"},
            conditionNames = {"isFaq"})
    interface RouterWithMissingCondition {

        String route(@V("kind") String kind);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            subAgentNames = {"faqAgent"},
            conditionNames = {"unknownCondition"})
    interface RouterWithUnresolvableCondition {

        String route(@V("kind") String kind);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            outputKey = "answer",
            subAgentNames = {"faqAgent", "bookingAgent"},
            conditionNames = {"isFaq", "isBooking"},
            otherwiseSubAgentName = "fallbackAgent")
    interface RouterWithOtherwise {

        String route(@V("kind") String kind);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterConditionalAgent(
            subAgentNames = {"faqAgent"},
            otherwiseSubAgentName = "fallbackAgent")
    interface RouterWithOtherwiseButNoCondition {

        String route(@V("kind") String kind);
    }

    @Test
    void otherwiseSubAgentRunsOnlyWhenNoConditionIsTrue() {
        RouterWithOtherwise router =
                CommonAgentCreator.create(lookupWithAgentsAndConditions(), RouterWithOtherwise.class);

        assertEquals("fallback", router.route("other"));
        assertEquals("faq", router.route("faq"));
        assertEquals("booking", router.route("booking"));
    }

    @Test
    void otherwiseSubAgentRequiresConditions() {
        Instance<Object> lookup = lookupWithAgentsAndConditions();

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> CommonAgentCreator.create(lookup, RouterWithOtherwiseButNoCondition.class));
        assertTrue(e.getMessage().contains("otherwiseSubAgentName"));
    }

    @Test
    void routesToTheSubAgentWhoseConditionIsTrue() {
        Router router = CommonAgentCreator.create(lookupWithAgentsAndConditions(), Router.class);

        assertEquals("faq", router.route("faq"));
        assertEquals("booking", router.route("booking"));
    }

    @Test
    void blankConditionAlwaysRunsTheSubAgent() {
        RouterWithUnconditionalAgent router =
                CommonAgentCreator.create(lookupWithAgentsAndConditions(), RouterWithUnconditionalAgent.class);

        assertEquals("fallback", router.route("other"));
    }

    @Test
    void conditionCountMustMatchSubAgentCount() {
        Instance<Object> lookup = lookupWithAgentsAndConditions();

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> CommonAgentCreator.create(lookup, RouterWithMissingCondition.class));
        assertTrue(e.getMessage().contains("conditionNames"));
    }

    @Test
    void unresolvableConditionFailsCreation() {
        Instance<Object> lookup = lookupWithAgentsAndConditions();

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class,
                () -> CommonAgentCreator.create(lookup, RouterWithUnresolvableCondition.class));
        assertTrue(e.getMessage().contains("unknownCondition"));
    }

    private static Instance<Object> lookupWithAgentsAndConditions() {
        Instance<Object> lookup = lookup();
        bind(lookup, "faqAgent", new FaqAgent());
        bind(lookup, "bookingAgent", new BookingAgent());
        bind(lookup, "fallbackAgent", new FallbackAgent());
        Predicate<AgenticScope> isFaq = scope -> "faq".equals(scope.readState("kind"));
        Predicate<AgenticScope> isBooking = scope -> "booking".equals(scope.readState("kind"));
        bind(lookup, "isFaq", isFaq);
        bind(lookup, "isBooking", isBooking);
        return lookup;
    }
}
