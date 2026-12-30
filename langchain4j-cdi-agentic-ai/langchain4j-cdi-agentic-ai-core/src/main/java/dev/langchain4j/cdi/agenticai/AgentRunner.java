package dev.langchain4j.cdi.agenticai;

/**
 * Runs the workflow of an agent of Jakarta Agentic AI for the code that calls an agent and wants what its workflow
 * produced, where firing its triggering event as a CDI event gives nothing back.
 *
 * <p>An application gets it by injection:
 *
 * <pre>{@code
 * @Inject
 * AgentRunner agents;
 *
 * Quote quote = agents.run(PricingAgent.class, order)
 *         .lastResult(Quote.class)
 *         .orElseThrow();
 * }</pre>
 *
 * No CDI event is fired: the other observers of the event type are not notified, and the qualifiers of the event
 * parameter of the {@code @Trigger} method play no part.
 */
public interface AgentRunner {

    /**
     * Runs the workflow of an agent, on the calling thread, and returns when the workflow has ended.
     *
     * @param agentClass the class of the agent, annotated with {@code jakarta.ai.agent.Agent}
     * @param event the event that triggers the workflow, of the type of the event parameter of the {@code @Trigger}
     *     method, not {@code null}
     * @return what the workflow produced. Its {@linkplain WorkflowState#status() status} tells a workflow that ran to
     *     its end from one that a decision stopped, and from one that did not start because its trigger only applies to
     *     an agent that exists already
     * @throws IllegalArgumentException when the class is not an agent of the application
     * @throws WorkflowFailedException when the workflow fails: its cause is the exception a phase threw and that no
     *     exception handler of the agent recovered from
     */
    WorkflowState run(Class<?> agentClass, Object event);
}
