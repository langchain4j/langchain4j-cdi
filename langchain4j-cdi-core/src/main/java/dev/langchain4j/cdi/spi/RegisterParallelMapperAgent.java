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
 * Stereotype to register an interface as a LangChain4j PARALLEL_MAPPER agent that applies a single sub-agent to each
 * item in a list read from the {@link dev.langchain4j.agentic.scope.AgenticScope}.
 *
 * <p>{@link #itemsKey()} is required and must name the scope key holding the list of items to map over. The first entry
 * in {@link #subAgentNames()} is the worker agent applied to each item.
 */
@Retention(RUNTIME)
@Target(ElementType.TYPE)
@Stereotype
public @interface RegisterParallelMapperAgent {

    /**
     * CDI scope for the agent bean. With a scope other than {@code @ApplicationScoped}, {@code @Singleton} and
     * {@code @Dependent}, the agentic scope is bound to the bean instance: the invocations of one instance share it,
     * and it is deleted when the instance is destroyed. A {@code @MemoryId} parameter or
     * {@link #defaultMemoryIdSupplierName()} takes precedence.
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

    /**
     * CDI bean names of the helper objects of this agent: beans whose instance methods carry the LangChain4j
     * declarative helper annotations (for example {@code @Output}, {@code @ErrorHandler} or
     * {@code @AgentListenerSupplier}) and configure this agent, like the static methods of the agent interface do. A
     * helper method cannot be private or final. An annotation can have a single helper, unless it can be repeated like
     * {@code @ActivationCondition}: the same annotation on a method of two helper beans, or on a method of a helper
     * bean and a static method of the agent interface, makes the creation of the agent fail. Supports expressions.
     *
     * @return the helper bean names
     */
    String[] helperNames() default {};

    /**
     * CDI bean name of an error handler invoked when a sub-agent fails.
     *
     * @return the error handler bean name
     */
    String errorHandlerName() default "";

    /**
     * CDI bean name of a function that provides the agent output from the agentic scope.
     *
     * @return the output provider bean name
     */
    String outputProviderName() default "";

    /**
     * CDI bean name of a consumer invoked before the agent executes.
     *
     * @return the before-call hook bean name
     */
    String beforeCallName() default "";

    /**
     * Names of the sub-agents; the first entry is the worker applied to each item.
     *
     * @return the sub-agent names
     */
    String[] subAgentNames() default {};

    /**
     * Whether a failure of any agent in the hierarchy compensates the previous successful tool invocations that declare
     * a {@code @CompensateFor} action, in reverse order.
     *
     * @return {@code true} to enable cross-agent compensation
     */
    boolean compensateOnError() default false;

    /**
     * CDI bean name of a {@code Supplier<Object>} giving the memory id of an invocation whose method has no
     * {@code @MemoryId} parameter. Supports expressions. It replaces the memory id of the bean instance that an agent
     * has with a CDI scope such as {@code @RequestScoped}, see {@link #scope()}.
     *
     * @return the default memory id supplier bean name
     */
    String defaultMemoryIdSupplierName() default "";

    /**
     * CDI bean name of the {@link java.util.concurrent.Executor} that runs the sub-agents in parallel. Blank means the
     * default executor of LangChain4j. Supports expressions.
     *
     * @return the executor bean name
     */
    String executorName() default "";

    /**
     * Key in {@link dev.langchain4j.agentic.scope.AgenticScope} that holds the list of items to map over. Required.
     *
     * @return the items key
     */
    String itemsKey();

    /**
     * CDI bean name of a {@code Predicate<AgenticScope>} that controls whether this agent runs when it is invoked as a
     * sub-agent of an agentic system. Blank means no activation condition. Takes precedence over an
     * {@code @ActivationCondition} method of the interface or of a helper bean. Supports expressions.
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
