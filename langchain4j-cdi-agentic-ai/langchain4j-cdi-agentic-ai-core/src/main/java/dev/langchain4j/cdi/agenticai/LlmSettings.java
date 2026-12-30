package dev.langchain4j.cdi.agenticai;

import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Gives the {@code jakarta.ai.agent.LargeLanguageModel} of an agent what LangChain4j offers beyond a prompt and an
 * answer: a chat model of its own, a system message, tools, retrieval and guardrails. It goes on the class of the
 * agent, beside {@code jakarta.ai.agent.Agent}, and applies to the queries the workflow of that agent makes.
 *
 * <pre>{@code
 * @Agent
 * @LlmSettings(
 *         chatModelName = "precise-model",
 *         systemMessage = "You check payments for fraud. Answer in JSON.",
 *         tools = CustomerHistory.class,
 *         contentRetrieverName = "fraudPolicies")
 * public class FraudAgent {
 *     @Trigger
 *     void onPayment(@Observes Payment payment) {}
 *
 *     @Decision
 *     Result check(Payment payment, LargeLanguageModel llm) {
 *         Verdict verdict = llm.query("Is this payment fraudulent? {}", Verdict.class, payment);
 *         return new Result(!verdict.fraud(), verdict);
 *     }
 * }
 * }</pre>
 *
 * The attributes have the names and the meaning of those of {@code @RegisterAIService} in langchain4j-cdi: a bean name
 * may be {@code "#default"}, a {@code ${...}} configuration expression or a {@code #{...}} Jakarta EL expression where
 * the modules that resolve them are present, and an empty value leaves the setting out.
 *
 * <p>An agent without this annotation, and a query made outside a workflow, use the default chat model alone. The
 * conversation of a workflow stays what the specification makes it: the earlier prompts and answers of the workflow.
 * The requests for tools and their results are part of it, and each prompt is kept as it was sent to the model: with
 * what retrieval added to it, and as the input guardrails rewrote it.
 *
 * <p>A query that a tool makes while a query of the same workflow is in progress stands alone: it is not part of the
 * conversation, and uses the default chat model without these settings.
 */
@Documented
@Inherited
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface LlmSettings {

    /**
     * The name of the {@code ChatModel} bean the queries of the agent are sent to.
     *
     * @return the bean name; empty for the chat model of the application, the one every other query uses
     */
    String chatModelName() default "";

    /**
     * The system message of the conversation of each workflow of the agent. It is plain text, not a template: <code>{{
     * </code> is refused.
     *
     * @return the message, empty for none
     */
    String systemMessage() default "";

    /**
     * The classes of the tools the model may call: each is looked up as a CDI bean, and created with its constructor
     * without parameters when it is not one.
     *
     * <p>A tool is obtained once for the agent and serves all its workflows, on every thread: a tool is to be
     * stateless, or a bean with a normal scope. A {@code @Dependent} tool lives as long as the application.
     *
     * <p>A tool, a tool provider, a retriever or a guardrail that is declared here and cannot be found or created fails
     * the queries of the agent, before the model is asked: the agent does not work without it.
     *
     * @return the tool classes
     */
    Class<?>[] tools() default {};

    /**
     * The names of the CDI beans whose methods are tools the model may call, in addition to {@link #tools()}.
     *
     * @return the bean names
     */
    String[] toolNames() default {};

    /**
     * The names of {@code ToolProvider} beans.
     *
     * @return the bean names
     */
    String[] toolProviderNames() default {};

    /**
     * The name of a {@code ToolArgumentsErrorHandler} bean. Without it, when the agent has tools, the handler
     * LangChain4j recommends is used: the error is sent to the model.
     *
     * @return the bean name
     */
    String toolArgumentsErrorHandlerName() default "";

    /**
     * The name of a {@code ToolExecutionErrorHandler} bean. Without it, when the agent has tools, the handler
     * LangChain4j recommends is used.
     *
     * @return the bean name
     */
    String toolExecutionErrorHandlerName() default "";

    /**
     * How many times at most the model may ask for tools before a query fails.
     *
     * @return the limit, positive; {@code -1} for the default of LangChain4j
     */
    int maxToolCallingRoundTrips() default -1;

    /**
     * Whether the tools the model asks for together are executed concurrently. They then run on other threads than the
     * workflow: they see no {@code @WorkflowScoped} bean.
     *
     * @return whether tools are executed concurrently
     */
    boolean executeToolsConcurrently() default false;

    /**
     * The name of an {@code Executor} bean to execute the tools on; naming one makes their execution concurrent.
     *
     * @return the bean name
     */
    String toolExecutorName() default "";

    /**
     * The name of a {@code ToolSearchStrategy} bean.
     *
     * @return the bean name
     */
    String toolSearchStrategyName() default "";

    /**
     * The name of the bean that decides what happens when the model asks for a tool that does not exist: a
     * {@code Function<ToolExecutionRequest, ToolExecutionResultMessage>}.
     *
     * @return the bean name
     */
    String hallucinatedToolNameStrategyName() default "";

    /**
     * The name of a {@code ContentRetriever} bean: what it finds for a prompt is sent to the model with it. Ignored
     * when {@link #retrievalAugmentorName()} names a bean. The queries of the agent fail when no bean has that name.
     *
     * @return the bean name
     */
    String contentRetrieverName() default "";

    /**
     * The name of a {@code RetrievalAugmentor} bean.
     *
     * @return the bean name
     */
    String retrievalAugmentorName() default "";

    /**
     * The classes of the guardrails that check each prompt before it is sent. They are looked up as CDI beans.
     *
     * @return the guardrail classes
     */
    Class<? extends InputGuardrail>[] inputGuardrails() default {};

    /**
     * The bean names of the input guardrails, used when {@link #inputGuardrails()} is empty.
     *
     * @return the bean names
     */
    String[] inputGuardrailNames() default {};

    /**
     * The name of an {@code InputGuardrailsConfig} bean.
     *
     * @return the bean name
     */
    String inputGuardrailsConfigName() default "";

    /**
     * The classes of the guardrails that check each answer of the model. They are looked up as CDI beans.
     *
     * @return the guardrail classes
     */
    Class<? extends OutputGuardrail>[] outputGuardrails() default {};

    /**
     * The bean names of the output guardrails, used when {@link #outputGuardrails()} is empty.
     *
     * @return the bean names
     */
    String[] outputGuardrailNames() default {};

    /**
     * The name of an {@code OutputGuardrailsConfig} bean.
     *
     * @return the bean name
     */
    String outputGuardrailsConfigName() default "";

    /**
     * The classes of the guardrails that check what the model asks of every tool of the agent.
     *
     * @return the guardrail classes
     */
    Class<? extends ToolInputGuardrail>[] toolInputGuardrails() default {};

    /**
     * The bean names of the tool input guardrails, used when {@link #toolInputGuardrails()} is empty.
     *
     * @return the bean names
     */
    String[] toolInputGuardrailNames() default {};

    /**
     * The name of a {@code ToolInputGuardrailsConfig} bean.
     *
     * @return the bean name
     */
    String toolInputGuardrailsConfigName() default "";

    /**
     * The classes of the guardrails that check what every tool of the agent returns.
     *
     * @return the guardrail classes
     */
    Class<? extends ToolOutputGuardrail>[] toolOutputGuardrails() default {};

    /**
     * The bean names of the tool output guardrails, used when {@link #toolOutputGuardrails()} is empty.
     *
     * @return the bean names
     */
    String[] toolOutputGuardrailNames() default {};

    /**
     * The name of a {@code ToolOutputGuardrailsConfig} bean.
     *
     * @return the bean name
     */
    String toolOutputGuardrailsConfigName() default "";

    /**
     * The name of a bean that changes the system message before each query: a {@code BiFunction<String,
     * InvocationContext, String>}. It is given {@link #systemMessage()}.
     *
     * @return the bean name
     */
    String systemMessageTransformerName() default "";

    /**
     * The names of {@code AiServiceListener} beans, notified of what happens during the queries of the agent.
     *
     * @return the bean names
     */
    String[] listenerNames() default {};
}
