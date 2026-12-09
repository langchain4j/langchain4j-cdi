package dev.langchain4j.cdi.aiservice;

import jakarta.enterprise.inject.Instance;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * The settings of the tool-calling loop of an AI service or agent, as named on its annotation.
 *
 * <p><b>Internal:</b> this record is public only because it is a component of {@link AiServiceSettings}, which the
 * agents share with the AI services. Applications should not use it.
 *
 * @param maxToolCallingRoundTrips maximum number of LLM responses with tool calls in one invocation, {@code -1} for the
 *     LangChain4j default
 * @param executeToolsConcurrently whether the tool calls of one LLM response are executed concurrently
 * @param toolExecutor the executor of the tool calls, or {@code null} for the default executor of LangChain4j
 */
public record ToolLoopSettings(int maxToolCallingRoundTrips, boolean executeToolsConcurrently, Executor toolExecutor) {

    /**
     * Resolves the tool-loop settings of an annotation. Naming an executor enables concurrent execution; when the
     * executor cannot be resolved, a warning is logged and {@code executeToolsConcurrently} applies as declared.
     *
     * @param lookup the CDI {@link Instance} used for bean resolution
     * @param maxToolCallingRoundTrips the maximum number of tool-calling round trips, {@code -1} for the default
     * @param executeToolsConcurrently whether the tool calls are executed concurrently
     * @param toolExecutorName bean name of the {@link Executor} of the tool calls, possibly an expression, blank for
     *     the default executor
     * @param ownerName name of the AI service or agent interface, for the log messages
     * @return the settings to apply to the builder, never {@code null}
     * @throws IllegalArgumentException when {@code maxToolCallingRoundTrips} is neither {@code -1} nor positive: with
     *     {@code 0} the first tool call fails, and LangChain4j never stops a loop with a lower value
     */
    public static ToolLoopSettings resolve(
            Instance<Object> lookup,
            int maxToolCallingRoundTrips,
            boolean executeToolsConcurrently,
            String toolExecutorName,
            String ownerName) {
        if (maxToolCallingRoundTrips != -1 && maxToolCallingRoundTrips < 1) {
            throw new IllegalArgumentException(ownerName
                    + ": maxToolCallingRoundTrips must be -1, for the LangChain4j default, or positive, but is "
                    + maxToolCallingRoundTrips);
        }
        Executor executor =
                CdiLookupHelper.resolveNamed(lookup, toolExecutorName, Executor.class, "toolExecutorName", "Executor");
        return executor == null
                ? new ToolLoopSettings(maxToolCallingRoundTrips, executeToolsConcurrently, null)
                : new ToolLoopSettings(maxToolCallingRoundTrips, true, executor);
    }

    /**
     * Applies the settings through the matching methods of a builder, leaving the LangChain4j defaults for those that
     * are not set.
     *
     * @param maxToolCallingRoundTripsSetter the {@code maxToolCallingRoundTrips(int)} method of the builder
     * @param concurrentExecutionSetter the {@code executeToolsConcurrently()} method of the builder
     * @param executorSetter the {@code executeToolsConcurrently(Executor)} method of the builder
     */
    public void apply(
            IntConsumer maxToolCallingRoundTripsSetter,
            Runnable concurrentExecutionSetter,
            Consumer<Executor> executorSetter) {
        if (maxToolCallingRoundTrips != -1) {
            maxToolCallingRoundTripsSetter.accept(maxToolCallingRoundTrips);
        }
        if (toolExecutor != null) {
            executorSetter.accept(toolExecutor);
        } else if (executeToolsConcurrently) {
            concurrentExecutionSetter.run();
        }
    }
}
