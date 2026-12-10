package dev.langchain4j.cdi.spi;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.TypedKey;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Stereotype;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Stereotype to register an interface as a LangChain4j A2A (Agent-to-Agent) agent that delegates to a remote A2A
 * server.
 *
 * <p>{@link #a2aServerUrl()} is required. Add the {@code langchain4j-cdi-a2a} module to the classpath to activate the
 * A2A protocol implementation.
 */
@Retention(RUNTIME)
@Target(ElementType.TYPE)
@Stereotype
public @interface RegisterA2AAgent {

    /**
     * CDI scope for the agent bean.
     *
     * @return the scope annotation class
     */
    Class<? extends Annotation> scope() default ApplicationScoped.class;

    /**
     * Name of the agent.
     *
     * @return the agent name
     */
    String name() default "";

    /**
     * Description of the agent.
     *
     * @return the agent description
     */
    String description() default "";

    /**
     * Key for storing the agent output in the agentic scope.
     *
     * @return the output key
     */
    String outputKey() default "";

    /**
     * Type-safe output key; takes precedence over {@link #outputKey()} when set.
     *
     * @return the typed output key class
     */
    Class<? extends TypedKey<?>> typedOutputKey() default Agent.NoTypedKey.class;

    /**
     * Whether the agent should execute asynchronously.
     *
     * @return true if asynchronous
     */
    boolean async() default false;

    /**
     * If true, the agent's execution will be silently skipped when any of its arguments is missing in the agentic
     * scope, instead of making the agentic system's execution fail.
     *
     * @return true if the agent is optional
     */
    boolean optional() default false;

    /**
     * Ignored: only the prompt of an AI agent can receive a summarized context, and the LangChain4j builder of this
     * topology has no such setting. A warning is logged when it is set.
     *
     * @return the agent names for context summarization
     * @deprecated ignored by this topology; set {@code summarizedContext} on the {@link RegisterSimpleAgent} whose
     *     prompt needs it
     */
    @Deprecated(since = "1.6.0")
    String[] summarizedContext() default {};

    /**
     * CDI bean name of an AgentListener to observe agent lifecycle events.
     *
     * @return the agent listener bean name
     */
    String agentListenerName() default "";

    // TODO: add errorHandlerName when A2AAgentBuilder exposes errorHandler()

    /**
     * URL of the A2A server. Required.
     *
     * @return the A2A server URL
     */
    String a2aServerUrl();

    /**
     * Tenant of the remote A2A server. Blank means no tenant. Supports expressions.
     *
     * @return the tenant
     */
    String tenant() default "";

    /**
     * Timeout, in seconds, to resolve the agent card of the remote agent. {@code -1} keeps the framework default.
     *
     * @return the resolution timeout in seconds
     */
    int resolutionTimeoutSeconds() default -1;

    /**
     * CDI bean name of a {@code Consumer} of the A2A client builder, to customize the client (for example its transport
     * or authentication). Blank means no customizer. Creation fails when the bean cannot be resolved: unlike the beans
     * named on the other agents, it sets how the remote agent is reached, so that ignoring it would only defer the
     * failure to the first call, or send that call without its authentication. Supports expressions.
     *
     * @return the client customizer bean name
     */
    String clientCustomizerName() default "";

    /**
     * CDI bean name of a {@code Supplier<Map<String, String>>} providing the HTTP headers sent when fetching the agent
     * card. Blank means no extra headers. Creation fails when the bean cannot be resolved, for the same reason as
     * {@link #clientCustomizerName()}. Supports expressions.
     *
     * @return the agent card headers bean name
     */
    String agentCardHeadersName() default "";

    /**
     * CDI bean name of an {@code A2AStreamingClientListener} called on each update event of a streaming A2A response;
     * it can stop consuming the stream and return early. Creation fails when the bean cannot be resolved, as for the
     * other beans named on an A2A agent. Supports expressions.
     *
     * @return the streaming client listener bean name
     */
    String streamingClientListenerName() default "";

    /**
     * CDI bean name of a {@code Predicate<AgenticScope>} that controls whether this agent runs when it is invoked as a
     * sub-agent of an agentic system. Blank means no activation condition. Supports expressions.
     *
     * @return the activation condition bean name
     */
    String activationConditionName() default "";

    /**
     * Human-readable description of the activation condition, used in logs, listeners and reports.
     *
     * @return the activation condition description
     */
    String activationConditionDescription() default "";
}
