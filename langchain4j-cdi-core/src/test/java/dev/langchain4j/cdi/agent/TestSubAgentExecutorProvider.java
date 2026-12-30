package dev.langchain4j.cdi.agent;

import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.cdi.agent.spi.SubAgentExecutorProvider;
import jakarta.enterprise.inject.Instance;
import java.util.Optional;

/** Makes a sub-agent of the beans of the tests that LangChain4j knows nothing about: {@link ForeignAgent}. */
public class TestSubAgentExecutorProvider implements SubAgentExecutorProvider {

    /** A bean that is no LangChain4j agent. */
    public static class ForeignAgent {
        Instance<Object> lookup;
        String beanName;

        String shout(String text) {
            return text.toUpperCase();
        }
    }

    /** A bean for which this provider fails as one does when a class it needs is not on the class path. */
    public static class UnloadableAgent {}

    /** A provider that the service loader cannot create. */
    public static class BrokenProvider implements SubAgentExecutorProvider {
        public BrokenProvider() {
            throw new IllegalStateException("This provider cannot be created");
        }

        @Override
        public Optional<Object> subAgentFor(Candidate candidate) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<Object> subAgentFor(Candidate candidate) {
        Object bean = candidate.bean();
        if (bean instanceof UnloadableAgent) {
            throw new NoClassDefFoundError("some/optional/Api");
        }
        if (!(bean instanceof ForeignAgent foreign)) {
            return Optional.empty();
        }
        foreign.lookup = candidate.lookup();
        foreign.beanName = candidate.beanName();
        return Optional.of(AgenticServices.nonAiAgentBuilder(scope -> foreign.shout((String) scope.readState("input")))
                .name("foreign")
                .description("An agent of another kind")
                .outputKey("shouted")
                .build());
    }
}
