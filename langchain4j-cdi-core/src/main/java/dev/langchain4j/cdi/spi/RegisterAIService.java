package dev.langchain4j.cdi.spi;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.inject.Stereotype;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

/**
 * Stereotype to register an interface as a LangChain4j AI Service.
 *
 * <p>Apply it on an interface that will be implemented dynamically by LangChain4j AiServices. You can optionally
 * reference named CDI beans to wire the service: models, retrievers, tools, memories, etc. If a property name is blank,
 * the dependency is ignored. For chatModelName, "#default" means select the default bean.
 */
@Retention(RUNTIME)
@Target(ElementType.TYPE)
@Stereotype
public @interface RegisterAIService {

    /**
     * CDI scope for the AI service bean.
     *
     * @return the scope annotation class
     */
    Class<? extends Annotation> scope() default RequestScoped.class;

    /**
     * Tool classes to wire into the AI service. Each class is resolved as a CDI bean when possible, or instantiated via
     * its no-arg constructor otherwise. Can be used together with {@link #toolProviderName()}: both are applied when
     * present. Avoid overlapping tool names across the two sources — LangChain4j will throw
     * {@code IllegalConfigurationException} at runtime if the same tool name appears more than once.
     *
     * @return the tool classes
     */
    Class<?>[] tools() default {};

    /**
     * CDI bean name of the chat model. Use "#default" for the default bean, or blank to skip.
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
     * CDI bean name of the content retriever. Blank means no retriever is wired.
     *
     * @return the content retriever bean name
     */
    String contentRetrieverName() default "";

    /**
     * CDI bean name of the moderation model. Blank means no moderation is applied.
     *
     * @return the moderation model bean name
     */
    String moderationModelName() default "";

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
     * CDI bean name of the retrieval augmentor. Takes precedence over content retriever when set.
     *
     * @return the retrieval augmentor bean name
     */
    String retrievalAugmentorName() default "";

    /**
     * Name of a CDI {@link dev.langchain4j.service.tool.ToolProvider} bean to wire into the AI service. Can be used
     * together with {@link #tools()}: both are applied when present. Avoid overlapping tool names across the two
     * sources — LangChain4j will throw {@code IllegalConfigurationException} at runtime if the same tool name appears
     * more than once. Blank means no {@code ToolProvider} is wired.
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
     * so that it can retry. Only applies when the AI service has tools.
     *
     * @return the tool arguments error handler bean name
     */
    String toolArgumentsErrorHandlerName() default "";

    /**
     * Name of a CDI {@link dev.langchain4j.service.tool.ToolExecutionErrorHandler} bean, called when a tool throws.
     * Blank installs the handler LangChain4j recommends, which fails the invocation unless the exception implements
     * {@code dev.langchain4j.exception.ToolErrorVisibleToLlm}, in which case its message is sent to the LLM. Only
     * applies when the AI service has tools.
     *
     * @return the tool execution error handler bean name
     */
    String toolExecutionErrorHandlerName() default "";

    /**
     * Maximum number of tool-calling round trips in one invocation of the AI service: each LLM response containing one
     * or more tool calls counts as one round trip. {@code -1} keeps the LangChain4j default (100). Any other value must
     * be positive, or the creation fails.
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
     * Named CDI beans implementing {@link dev.langchain4j.observability.api.listener.AiServiceListener} to register on
     * the AI service. Each listener receives lifecycle events (request issued, response received, errors, etc.) for
     * this service only. Unresolvable names are skipped with a WARNING log.
     *
     * <p>To capture model thinking/reasoning content, register a bean implementing
     * {@link dev.langchain4j.observability.api.listener.AiServiceResponseReceivedListener} and inspect
     * {@code event.response().aiMessage().thinking()}.
     *
     * @return the listener bean names
     */
    String[] listenerNames() default {};
}
