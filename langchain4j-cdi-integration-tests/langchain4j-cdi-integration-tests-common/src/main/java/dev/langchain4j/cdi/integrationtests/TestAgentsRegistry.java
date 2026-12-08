package dev.langchain4j.cdi.integrationtests;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.internal.AgentUtil;
import dev.langchain4j.agentic.planner.AgentInstance;
import dev.langchain4j.agentic.planner.AgentsRegistry;
import dev.langchain4j.service.V;
import java.util.Map;

/** An agents registry for integration testing, discovered through {@link java.util.ServiceLoader}. */
public class TestAgentsRegistry implements AgentsRegistry {

    /** The registered agent: increments the {@code count} state. */
    public static class RegisteredCounter {

        /** Creates a new instance. */
        public RegisteredCounter() {}

        /**
         * Increments the count.
         *
         * @param count the current count
         * @return the incremented count
         */
        @Agent(name = "registeredCounter", outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    private final Map<String, AgentInstance> agents =
            Map.of("registeredCounter", AgentUtil.agentToExecutor(new RegisteredCounter()));

    /** Creates a new instance. */
    public TestAgentsRegistry() {}

    @Override
    public Map<String, AgentInstance> allAgents() {
        return agents;
    }

    @Override
    public AgentInstance getAgent(String name) {
        AgentInstance agent = agents.get(name);
        if (agent == null) {
            throw new IllegalStateException("No agent found with name: " + name);
        }
        return agent;
    }
}
