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
 * Stereotype to register an interface as a LangChain4j CONDITIONAL agent that routes to sub-agents based on conditions.
 */
@Retention(RUNTIME)
@Target(ElementType.TYPE)
@Stereotype
public @interface RegisterConditionalAgent {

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
     * Names of the sub-agents to route to based on conditions.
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
     * CDI bean names of the conditions of the sub-agents: {@code Predicate<AgenticScope>} beans, one per entry of
     * {@link #subAgentNames()}, in the same order. A sub-agent runs only when its condition is true; a blank entry
     * makes it run always. When empty, every sub-agent runs. Supports expressions.
     *
     * @return the condition bean names
     */
    String[] conditionNames() default {};

    /**
     * Descriptions of the conditions, one per entry of {@link #conditionNames()}, in the same order. Optional.
     *
     * @return the condition descriptions
     */
    String[] conditionDescriptions() default {};

    /**
     * CDI bean name of the sub-agent that runs when none of the conditions of {@link #conditionNames()} is true.
     * Requires {@link #conditionNames()}. Supports expressions.
     *
     * @return the name of the otherwise sub-agent
     */
    String otherwiseSubAgentName() default "";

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
