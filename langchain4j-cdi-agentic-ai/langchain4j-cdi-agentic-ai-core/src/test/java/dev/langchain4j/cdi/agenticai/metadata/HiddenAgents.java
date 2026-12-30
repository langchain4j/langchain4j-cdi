package dev.langchain4j.cdi.agenticai.metadata;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Trigger;
import jakarta.enterprise.event.Observes;

/**
 * Agents that {@link AgentMetadataReaderTest} loads without their class file. They are top-level classes because a
 * nested class cannot be loaded apart from the class it is nested in.
 */
final class HiddenAgents {
    private HiddenAgents() {}
}

@Agent
class HiddenUnorderedAgent {
    @Trigger
    public void onText(@Observes String text) {}

    @Action
    public void first() {}

    @Action
    public void second() {}
}

@Agent
class HiddenOrderedAgent {
    @Trigger
    public void onText(@Observes String text) {}

    @Action(order = 1)
    public void first() {}

    @Action(order = 2)
    public void second() {}
}

@Agent
class HiddenTiedAgent {
    @Trigger
    public void onText(@Observes String text) {}

    @Action(order = 1)
    public void first() {}

    @Action(order = 1)
    public void second() {}
}

@Agent
class HiddenSingleStepAgent {
    @Trigger
    public void onText(@Observes String text) {}

    @Action
    public void only() {}
}
