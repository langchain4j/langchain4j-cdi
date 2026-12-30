package dev.langchain4j.cdi.agenticai;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Says how an agent of Jakarta Agentic AI (a class annotated with {@code jakarta.ai.agent.Agent}) takes part in a
 * LangChain4j agentic system, when its bean name is among the {@code subAgentNames} of a topology such as
 * {@code @RegisterSequenceAgent}.
 *
 * <p>The annotation is optional. An agent is a sub-agent as soon as a topology names it: its workflow runs when its
 * turn comes, started with a value of the {@code AgenticScope} as its triggering event, and what the workflow produced
 * is written back to the scope. Its name and description are those of {@code @Agent}.
 *
 * <pre>{@code
 * @Agent(description = "Prices an order")
 * @SubAgent(inputKey = "order", outputKey = "quote", outputType = Quote.class)
 * public class PricingAgent {
 *     @Trigger
 *     void onOrder(@Observes Order order) { ... }
 *
 *     @Action
 *     Quote price(Order order, LargeLanguageModel llm) { ... }
 * }
 *
 * @RegisterSequenceAgent(subAgentNames = {"pricingAgent", "reviewer"}, outputKey = "review")
 * public interface OrderPipeline {
 *     String handle(@V("order") Order order);
 * }
 * }</pre>
 *
 * The workflow runs on the thread of the topology and ends before the next sub-agent starts. No CDI event is fired:
 * other observers of the event type are not notified. In a parallel topology each sub-agent runs on a thread of its
 * own, with its own workflow and its own {@code @WorkflowScoped} beans.
 *
 * <p>Only a workflow that ran to its end has a result. One that a decision stopped has none, whatever the decision
 * returned, and LangChain4j then removes the {@link #outputKey()} from the scope, as for any agent without output: what
 * an earlier run wrote there is not left to be taken for the result of this one.
 *
 * <p>A workflow that fails fails the sub-agent with the exception the phase threw: the topology, and its error handler
 * if it has one, find it among the causes of the exception LangChain4j reports.
 *
 * <p>The same workflow can be run from the code of the application with an
 * {@link dev.langchain4j.cdi.agenticai.AgentRunner}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface SubAgent {

    /**
     * The key of the {@code AgenticScope} whose value is the triggering event of the workflow. The agent declares it to
     * LangChain4j as its argument, of the event type of the {@code @Trigger} method: a topology that plans (supervisor,
     * planner) knows what the agent takes, and a value that a model produced is converted to that type.
     *
     * <p>Without it the key is the simple name of the event class with its first letter in lower case, {@code order}
     * for an {@code Order}; when the scope has no such key, the event is the one value of the scope that is of the
     * event type, and the agent fails when the scope holds none, or several different ones. What the agent wrote itself
     * under its {@link #outputKey()} does not count. Name the key when the event is of a common type, such as a
     * {@code String}: the scope of a topology soon holds several.
     *
     * @return the key, empty for the default
     */
    String inputKey() default "";

    /**
     * The key of the {@code AgenticScope} under which the result of the workflow is written.
     *
     * @return the key, empty for the name of the agent
     */
    String outputKey() default "";

    /**
     * The type of the result of the workflow: the value of that type most recently returned by a phase. A
     * {@code jakarta.ai.agent.Result} counts, and so do its details.
     *
     * <p>With the default, {@code Object}, the result is the last value a phase returned. A workflow in which no phase
     * returned a value of the type has no result.
     *
     * @return the type of the result
     */
    Class<?> outputType() default Object.class;
}
