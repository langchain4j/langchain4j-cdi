package dev.langchain4j.cdi.aiservice;

import dev.langchain4j.service.AiServices;
import jakarta.enterprise.inject.Instance;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The settings of the tool-calling loop of an AI service or agent, as named on its annotation.
 *
 * @param maxToolCallingRoundTrips maximum number of LLM responses with tool calls in one invocation, {@code -1} for the
 *     LangChain4j default
 * @param executeToolsConcurrently whether the tool calls of one LLM response are executed concurrently
 * @param toolExecutor the executor of the tool calls, or {@code null} for the default executor of LangChain4j
 */
public record ToolLoopSettings(int maxToolCallingRoundTrips, boolean executeToolsConcurrently, Executor toolExecutor) {

    private static final Logger LOGGER = Logger.getLogger(ToolLoopSettings.class.getName());

    /**
     * Resolves the tool-loop settings of an annotation. Naming an executor enables concurrent execution; when the
     * executor cannot be resolved, a warning is logged and the tools run concurrently on the default executor.
     *
     * @param lookup the CDI {@link Instance} used for bean resolution
     * @param maxToolCallingRoundTrips the maximum number of tool-calling round trips, {@code -1} for the default
     * @param executeToolsConcurrently whether the tool calls are executed concurrently
     * @param toolExecutorName bean name of the {@link Executor} of the tool calls, possibly an expression, blank for
     *     the default executor
     * @param ownerName name of the AI service or agent interface, for the log messages
     * @return the settings to apply to the builder, never {@code null}
     */
    public static ToolLoopSettings resolve(
            Instance<Object> lookup,
            int maxToolCallingRoundTrips,
            boolean executeToolsConcurrently,
            String toolExecutorName,
            String ownerName) {
        String executorName = CdiLookupHelper.resolveExpression(toolExecutorName);
        if (!CdiLookupHelper.hasText(executorName)) {
            return new ToolLoopSettings(maxToolCallingRoundTrips, executeToolsConcurrently, null);
        }
        Executor executor = CdiLookupHelper.resolveSingle(lookup, Executor.class, executorName);
        if (executor == null) {
            LOGGER.log(
                    Level.WARNING,
                    "Tool executor ''{0}'' of {1} is not resolvable, the tools run on the default executor",
                    new Object[] {executorName, ownerName});
        }
        return new ToolLoopSettings(maxToolCallingRoundTrips, true, executor);
    }

    /**
     * Applies the settings to an AI service builder, leaving the LangChain4j defaults for those that are not set.
     *
     * @param builder the AI service builder
     */
    public void applyTo(AiServices<?> builder) {
        apply(builder::maxToolCallingRoundTrips, builder::executeToolsConcurrently, builder::executeToolsConcurrently);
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
