package dev.langchain4j.cdi.spi;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.TypedKey;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Stereotype;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Stereotype to register an interface as a LangChain4j SIMPLE agent backed by a plain AI service.
 *
 * <p>All CDI dependencies are resolved exclusively by name. Use {@code "#default"} to select the default bean of a
 * type, leave blank to skip, or provide an explicit bean name (or an expression resolved via
 * {@code ExpressionResolver}).
 */
@Retention(RUNTIME)
@Target(ElementType.TYPE)
@Stereotype
public @interface RegisterSimpleAgent {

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
     * Names of other agents whose conversation context should be summarized and injected into this agent's prompt.
     * Needs an entry method annotated with {@code @Agent}; ignored otherwise, with a warning.
     *
     * @return the agent names for context summarization
     */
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

    // TODO: add errorHandlerName when AgentBuilder exposes errorHandler()

    /**
     * CDI bean name of the chat model. Use {@code "#default"} for the default bean, or blank to skip.
     *
     * @return the chat model bean name
     */
    String chatModelName() default "#default";

    /**
     * CDI bean name of the streaming chat model. Blank means no streaming model is wired.
     *
     * @return the streaming chat model bean name
     */
    String streamingChatModelName() default "";

    /**
     * Tool classes to wire into the agent. Each class is resolved as a CDI bean when possible, or instantiated via its
     * no-arg constructor otherwise. Can be used together with {@link #toolNames()} and {@link #toolProviderName()}: all
     * present sources are applied. Avoid overlapping tool names across sources — LangChain4j will throw
     * {@code IllegalConfigurationException} at runtime if the same tool name appears more than once.
     *
     * @return the tool classes
     */
    Class<?>[] tools() default {};

    /**
     * CDI bean names of tool objects to register. Each name must resolve to a {@code @Named} CDI bean. Can be used
     * together with {@link #tools()} and {@link #toolProviderName()}.
     *
     * @return the tool bean names
     */
    String[] toolNames() default {};

    /**
     * CDI bean name of the tool provider. Blank means no provider is wired.
     *
     * @return the tool provider bean name
     */
    String toolProviderName() default "";

    /**
     * CDI bean names of more tool providers, added to the one named by {@link #toolProviderName()}. Unresolvable names
     * are skipped with a warning. Supports expressions.
     *
     * @return the tool provider bean names
     */
    String[] toolProviderNames() default {};

    /**
     * Name of a CDI {@link dev.langchain4j.service.tool.ToolArgumentsErrorHandler} bean, called when the LLM generates
     * invalid arguments for a tool. Blank installs the handler LangChain4j recommends, which sends the error to the LLM
     * so that it can retry. Only applies when the agent has tools.
     *
     * @return the tool arguments error handler bean name
     */
    String toolArgumentsErrorHandlerName() default "";

    /**
     * Name of a CDI {@link dev.langchain4j.service.tool.ToolExecutionErrorHandler} bean, called when a tool throws.
     * Blank installs the handler LangChain4j recommends, which fails the invocation unless the exception implements
     * {@code dev.langchain4j.exception.ToolErrorVisibleToLlm}, in which case its message is sent to the LLM. Only
     * applies when the agent has tools.
     *
     * @return the tool execution error handler bean name
     */
    String toolExecutionErrorHandlerName() default "";

    /**
     * Maximum number of tool-calling round trips in one invocation of the agent: each LLM response containing one or
     * more tool calls counts as one round trip. {@code -1} keeps the LangChain4j default (100). Any other value must be
     * positive, or the creation fails.
     *
     * @return the maximum number of tool-calling round trips
     */
    int maxToolCallingRoundTrips() default -1;

    /**
     * Whether the tool calls of one LLM response are executed concurrently, on the default executor of LangChain4j
     * unless {@link #toolExecutorName()} names one.
     *
     * @return {@code true} to execute the tools concurrently
     */
    boolean executeToolsConcurrently() default false;

    /**
     * CDI bean name of the {@link java.util.concurrent.Executor} that executes the tool calls concurrently. Setting it
     * enables concurrent execution, as {@link #executeToolsConcurrently()} does. Blank means the default executor of
     * LangChain4j. When the bean cannot be resolved, a warning is logged and {@link #executeToolsConcurrently()}
     * applies. Supports expressions.
     *
     * @return the tool executor bean name
     */
    String toolExecutorName() default "";

    /**
     * CDI bean name of the {@link dev.langchain4j.service.tool.search.ToolSearchStrategy} with which the LLM discovers
     * the tools it needs, instead of receiving them all upfront. Blank means every tool is sent to the LLM. Supports
     * expressions.
     *
     * @return the tool search strategy bean name
     */
    String toolSearchStrategyName() default "";

    /**
     * CDI bean name of a {@code Function<ToolExecutionRequest, ToolExecutionResultMessage>} called when the LLM asks
     * for a tool that does not exist. Blank keeps the LangChain4j default, which throws an exception. Supports
     * expressions.
     *
     * @return the hallucinated tool name strategy bean name
     */
    String hallucinatedToolNameStrategyName() default "";

    /**
     * CDI bean name of the chat memory. Blank means no chat memory is wired.
     *
     * @return the chat memory bean name
     */
    String chatMemoryName() default "";

    /**
     * CDI bean name of the chat memory provider. Blank means no provider is wired.
     *
     * @return the chat memory provider bean name
     */
    String chatMemoryProviderName() default "";

    /**
     * CDI bean name of the content retriever. Blank means no retriever is wired.
     *
     * @return the content retriever bean name
     */
    String contentRetrieverName() default "";

    /**
     * CDI bean name of the retrieval augmentor. Takes precedence over content retriever when set.
     *
     * @return the retrieval augmentor bean name
     */
    String retrievalAugmentorName() default "";

    /**
     * Input guardrail classes to validate messages before sending to the LLM. If a class is a CDI managed bean, the
     * bean instance is used; otherwise it is instantiated via its no-arg constructor. Mutually exclusive with
     * {@link #inputGuardrailNames()}: if both are specified, only the classes are used and the names are ignored.
     *
     * @return the input guardrail classes
     */
    Class<? extends InputGuardrail>[] inputGuardrails() default {};

    /**
     * Output guardrail classes to validate LLM responses before returning them. If a class is a CDI managed bean, the
     * bean instance is used; otherwise it is instantiated via its no-arg constructor. Mutually exclusive with
     * {@link #outputGuardrailNames()}: if both are specified, only the classes are used and the names are ignored.
     *
     * @return the output guardrail classes
     */
    Class<? extends OutputGuardrail>[] outputGuardrails() default {};

    /**
     * Named CDI beans implementing {@link InputGuardrail} to validate messages before sending to the LLM. Unresolvable
     * names are skipped with a WARNING log. Mutually exclusive with {@link #inputGuardrails()}: if both are specified,
     * only the classes are used and the names are ignored.
     *
     * @return the input guardrail bean names
     */
    String[] inputGuardrailNames() default {};

    /**
     * Named CDI beans implementing {@link OutputGuardrail} to validate LLM responses before returning them.
     * Unresolvable names are skipped with a WARNING log. Mutually exclusive with {@link #outputGuardrails()}: if both
     * are specified, only the classes are used and the names are ignored.
     *
     * @return the output guardrail bean names
     */
    String[] outputGuardrailNames() default {};

    /**
     * CDI bean name of the {@link dev.langchain4j.guardrail.config.InputGuardrailsConfig} of the input guardrails.
     * Supports expressions.
     *
     * @return the input guardrails configuration bean name
     */
    String inputGuardrailsConfigName() default "";

    /**
     * CDI bean name of the {@link dev.langchain4j.guardrail.config.OutputGuardrailsConfig} of the output guardrails,
     * such as the maximum number of retries. Supports expressions.
     *
     * @return the output guardrails configuration bean name
     */
    String outputGuardrailsConfigName() default "";

    /**
     * Tool input guardrail classes, applied to the arguments of every tool call before the tool runs: a guardrail can
     * reject the call or rewrite its arguments. They are added to the ones declared with {@code @ToolInputGuardrails}
     * on a tool. If a class is a CDI managed bean, the bean instance is used; otherwise it is instantiated via its
     * no-arg constructor. Mutually exclusive with {@link #toolInputGuardrailNames()}: if both are specified, only the
     * classes are used and the names are ignored.
     *
     * @return the tool input guardrail classes
     */
    Class<? extends ToolInputGuardrail>[] toolInputGuardrails() default {};

    /**
     * Tool output guardrail classes, applied to the result of every tool call before the LLM gets it: a guardrail can
     * reject the result or replace it. They are added to the ones declared with {@code @ToolOutputGuardrails} on a
     * tool. If a class is a CDI managed bean, the bean instance is used; otherwise it is instantiated via its no-arg
     * constructor. Mutually exclusive with {@link #toolOutputGuardrailNames()}: if both are specified, only the classes
     * are used and the names are ignored.
     *
     * @return the tool output guardrail classes
     */
    Class<? extends ToolOutputGuardrail>[] toolOutputGuardrails() default {};

    /**
     * Named CDI beans implementing {@link ToolInputGuardrail}, applied to the arguments of every tool call before the
     * tool runs. Unresolvable names are skipped with a WARNING log. Mutually exclusive with
     * {@link #toolInputGuardrails()}: if both are specified, only the classes are used and the names are ignored.
     * Supports expressions.
     *
     * @return the tool input guardrail bean names
     */
    String[] toolInputGuardrailNames() default {};

    /**
     * Named CDI beans implementing {@link ToolOutputGuardrail}, applied to the result of every tool call before the LLM
     * gets it. Unresolvable names are skipped with a WARNING log. Mutually exclusive with
     * {@link #toolOutputGuardrails()}: if both are specified, only the classes are used and the names are ignored.
     * Supports expressions.
     *
     * @return the tool output guardrail bean names
     */
    String[] toolOutputGuardrailNames() default {};

    /**
     * CDI bean name of the {@link dev.langchain4j.guardrail.config.ToolInputGuardrailsConfig} of the tool input
     * guardrails, such as the note that tells the LLM that a guardrail rewrote the arguments of its call. It applies to
     * every tool, also to the guardrails declared on the tool itself. Supports expressions.
     *
     * @return the tool input guardrails configuration bean name
     */
    String toolInputGuardrailsConfigName() default "";

    /**
     * CDI bean name of the {@link dev.langchain4j.guardrail.config.ToolOutputGuardrailsConfig} of the tool output
     * guardrails. It applies to every tool, also to the guardrails declared on the tool itself. Supports expressions.
     *
     * @return the tool output guardrails configuration bean name
     */
    String toolOutputGuardrailsConfigName() default "";

    /**
     * CDI bean name of a transformer of the system message, applied before each call to the LLM: a
     * {@code UnaryOperator<String>}, or a {@code BiFunction<String, InvocationContext, String>} to also read the
     * invocation context. Supports expressions.
     *
     * @return the system message transformer bean name
     */
    String systemMessageTransformerName() default "";

    /**
     * CDI bean name of a {@code Function<AgenticScope, String>} providing more context from the agentic scope to the
     * prompt of the agent. Needs an entry method annotated with {@code @Agent}; ignored otherwise, with a warning.
     * Supports expressions.
     *
     * @return the context provider bean name
     */
    String contextName() default "";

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
