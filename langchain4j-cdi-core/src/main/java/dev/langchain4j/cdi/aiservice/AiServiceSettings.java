package dev.langchain4j.cdi.aiservice;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.guardrail.config.InputGuardrailsConfig;
import dev.langchain4j.guardrail.config.OutputGuardrailsConfig;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.search.ToolSearchStrategy;
import jakarta.enterprise.inject.Instance;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The tool providers of an AI service or agent, and the other settings of its builder that its annotation names as CDI
 * beans: the tool search strategy, the hallucinated tool name strategy, the guardrails configurations and the system
 * message transformer. Each one is {@code null} when it is not named.
 *
 * @param toolProviders the tool providers, never {@code null}
 * @param toolSearchStrategy lets the LLM discover the tools it needs instead of receiving them all upfront
 * @param hallucinatedToolNameStrategy answers the LLM when it asks for a tool that does not exist
 * @param inputGuardrailsConfig the configuration of the input guardrails
 * @param outputGuardrailsConfig the configuration of the output guardrails
 * @param systemMessageTransformer transforms the system message before each call to the LLM
 */
public record AiServiceSettings(
        List<ToolProvider> toolProviders,
        ToolSearchStrategy toolSearchStrategy,
        Function<ToolExecutionRequest, ToolExecutionResultMessage> hallucinatedToolNameStrategy,
        InputGuardrailsConfig inputGuardrailsConfig,
        OutputGuardrailsConfig outputGuardrailsConfig,
        BiFunction<String, InvocationContext, String> systemMessageTransformer) {

    private static final Logger LOGGER = Logger.getLogger(AiServiceSettings.class.getName());

    /**
     * Starts the resolution of the beans named on an annotation: each setter of the returned builder takes the
     * attribute of the same name.
     *
     * @param lookup the CDI {@link Instance} used for bean resolution
     * @return the builder, whose {@link Builder#resolve()} resolves the beans
     */
    public static Builder builder(Instance<Object> lookup) {
        return new Builder(lookup);
    }

    /**
     * Applies the settings that are set through the matching methods of a builder, leaving the LangChain4j defaults for
     * the others. The setters take different types, so that two of them cannot be swapped.
     *
     * @param toolProvidersSetter the {@code toolProviders(List)} method of the builder
     * @param toolSearchStrategySetter the {@code toolSearchStrategy} method of the builder
     * @param hallucinatedToolNameStrategySetter the {@code hallucinatedToolNameStrategy} method of the builder
     * @param inputGuardrailsConfigSetter the {@code inputGuardrailsConfig} method of the builder
     * @param outputGuardrailsConfigSetter the {@code outputGuardrailsConfig} method of the builder
     * @param systemMessageTransformerSetter the {@code systemMessageTransformer} method of the builder
     */
    public void apply(
            Consumer<List<ToolProvider>> toolProvidersSetter,
            Consumer<ToolSearchStrategy> toolSearchStrategySetter,
            Consumer<Function<ToolExecutionRequest, ToolExecutionResultMessage>> hallucinatedToolNameStrategySetter,
            Consumer<InputGuardrailsConfig> inputGuardrailsConfigSetter,
            Consumer<OutputGuardrailsConfig> outputGuardrailsConfigSetter,
            Consumer<BiFunction<String, InvocationContext, String>> systemMessageTransformerSetter) {
        if (!toolProviders.isEmpty()) {
            toolProvidersSetter.accept(toolProviders);
        }
        applyIfSet(toolSearchStrategy, toolSearchStrategySetter);
        applyIfSet(hallucinatedToolNameStrategy, hallucinatedToolNameStrategySetter);
        applyIfSet(inputGuardrailsConfig, inputGuardrailsConfigSetter);
        applyIfSet(outputGuardrailsConfig, outputGuardrailsConfigSetter);
        applyIfSet(systemMessageTransformer, systemMessageTransformerSetter);
    }

    /**
     * Applies the settings to an AI service builder, leaving the LangChain4j defaults for those that are not set.
     *
     * @param builder the AI service builder
     */
    public void applyTo(AiServices<?> builder) {
        apply(
                builder::toolProviders,
                builder::toolSearchStrategy,
                builder::hallucinatedToolNameStrategy,
                builder::inputGuardrailsConfig,
                builder::outputGuardrailsConfig,
                builder::systemMessageTransformer);
    }

    private static <T> void applyIfSet(T value, Consumer<T> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }

    /** Collects the bean names of an annotation, then resolves the beans. Blank names are ignored. */
    public static final class Builder {

        private final Instance<Object> lookup;
        private String toolProviderName = "";
        private String[] toolProviderNames = {};
        private String toolSearchStrategyName = "";
        private String hallucinatedToolNameStrategyName = "";
        private String inputGuardrailsConfigName = "";
        private String outputGuardrailsConfigName = "";
        private String systemMessageTransformerName = "";

        private Builder(Instance<Object> lookup) {
            this.lookup = lookup;
        }

        /**
         * @param toolProviderName name of a {@link ToolProvider} bean, {@code "#default"} for the default one
         * @return this builder
         */
        public Builder toolProviderName(String toolProviderName) {
            this.toolProviderName = toolProviderName;
            return this;
        }

        /**
         * @param toolProviderNames names of more {@link ToolProvider} beans
         * @return this builder
         */
        public Builder toolProviderNames(String... toolProviderNames) {
            this.toolProviderNames = toolProviderNames;
            return this;
        }

        /**
         * @param toolSearchStrategyName name of a {@link ToolSearchStrategy} bean
         * @return this builder
         */
        public Builder toolSearchStrategyName(String toolSearchStrategyName) {
            this.toolSearchStrategyName = toolSearchStrategyName;
            return this;
        }

        /**
         * @param hallucinatedToolNameStrategyName name of a {@code Function<ToolExecutionRequest,
         *     ToolExecutionResultMessage>} bean
         * @return this builder
         */
        public Builder hallucinatedToolNameStrategyName(String hallucinatedToolNameStrategyName) {
            this.hallucinatedToolNameStrategyName = hallucinatedToolNameStrategyName;
            return this;
        }

        /**
         * @param inputGuardrailsConfigName name of an {@link InputGuardrailsConfig} bean
         * @return this builder
         */
        public Builder inputGuardrailsConfigName(String inputGuardrailsConfigName) {
            this.inputGuardrailsConfigName = inputGuardrailsConfigName;
            return this;
        }

        /**
         * @param outputGuardrailsConfigName name of an {@link OutputGuardrailsConfig} bean
         * @return this builder
         */
        public Builder outputGuardrailsConfigName(String outputGuardrailsConfigName) {
            this.outputGuardrailsConfigName = outputGuardrailsConfigName;
            return this;
        }

        /**
         * @param systemMessageTransformerName name of a {@code UnaryOperator<String>} or {@code BiFunction<String,
         *     InvocationContext, String>} bean
         * @return this builder
         */
        public Builder systemMessageTransformerName(String systemMessageTransformerName) {
            this.systemMessageTransformerName = systemMessageTransformerName;
            return this;
        }

        /**
         * Resolves the named beans. A name that cannot be resolved, or a bean of another type, is logged as a warning
         * and ignored.
         *
         * @return the settings, never {@code null}
         */
        public AiServiceSettings resolve() {
            List<ToolProvider> toolProviders = new ArrayList<>();
            ToolProvider toolProvider = CdiLookupHelper.resolveSingle(lookup, ToolProvider.class, toolProviderName);
            if (toolProvider != null) {
                toolProviders.add(toolProvider);
            }
            for (String name : toolProviderNames) {
                ToolProvider named = CdiLookupHelper.resolveNamed(
                        lookup, name, ToolProvider.class, "toolProviderNames", "ToolProvider");
                if (named != null) {
                    toolProviders.add(named);
                }
            }
            return new AiServiceSettings(
                    toolProviders,
                    CdiLookupHelper.resolveNamed(
                            lookup,
                            toolSearchStrategyName,
                            ToolSearchStrategy.class,
                            "toolSearchStrategyName",
                            "ToolSearchStrategy"),
                    CdiLookupHelper.resolveNamed(
                            lookup,
                            hallucinatedToolNameStrategyName,
                            Function.class,
                            "hallucinatedToolNameStrategyName",
                            "Function<ToolExecutionRequest, ToolExecutionResultMessage>"),
                    CdiLookupHelper.resolveNamed(
                            lookup,
                            inputGuardrailsConfigName,
                            InputGuardrailsConfig.class,
                            "inputGuardrailsConfigName",
                            "InputGuardrailsConfig"),
                    CdiLookupHelper.resolveNamed(
                            lookup,
                            outputGuardrailsConfigName,
                            OutputGuardrailsConfig.class,
                            "outputGuardrailsConfigName",
                            "OutputGuardrailsConfig"),
                    resolveSystemMessageTransformer(lookup, systemMessageTransformerName));
        }
    }

    /**
     * Resolves the system message transformer, a {@code BiFunction<String, InvocationContext, String>} or a
     * {@code UnaryOperator<String>}, as the {@code BiFunction} that the AI service and agent builders take.
     */
    @SuppressWarnings("unchecked")
    private static BiFunction<String, InvocationContext, String> resolveSystemMessageTransformer(
            Instance<Object> lookup, String systemMessageTransformerName) {
        Object transformer = CdiLookupHelper.resolveNamed(
                lookup,
                systemMessageTransformerName,
                Object.class,
                "systemMessageTransformerName",
                "UnaryOperator<String> or BiFunction<String, InvocationContext, String>");
        if (transformer instanceof BiFunction<?, ?, ?> biFunction) {
            return (BiFunction<String, InvocationContext, String>) biFunction;
        }
        if (transformer instanceof UnaryOperator<?> unaryOperator) {
            UnaryOperator<String> operator = (UnaryOperator<String>) unaryOperator;
            return (message, invocationContext) -> operator.apply(message);
        }
        if (transformer != null) {
            LOGGER.log(
                    Level.WARNING,
                    "systemMessageTransformerName ''{0}'' resolved to a bean of type {1} which is neither a"
                            + " UnaryOperator<String> nor a BiFunction<String, InvocationContext, String>; ignoring",
                    new Object[] {
                        CdiLookupHelper.resolveExpression(systemMessageTransformerName),
                        transformer.getClass().getName()
                    });
        }
        return null;
    }
}
