package dev.langchain4j.cdi.agent.a2a;

import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.internal.A2AClientBuilder;
import dev.langchain4j.agentic.observability.A2AStreamingClientListener;
import dev.langchain4j.agentic.observability.AgentListener;
import dev.langchain4j.cdi.agent.CommonAgentCreator;
import dev.langchain4j.cdi.agent.spi.A2AAgentBuilder;
import dev.langchain4j.cdi.aiservice.CdiLookupHelper;
import dev.langchain4j.cdi.spi.RegisterA2AAgent;
import jakarta.enterprise.inject.Instance;
import java.time.Duration;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Default {@link A2AAgentBuilder} implementation that creates A2A agent proxies using the LangChain4j
 * {@link AgenticServices#a2aBuilder(String, Class)} API. Discovered via {@link java.util.ServiceLoader}.
 */
public class DefaultA2AAgentBuilder implements A2AAgentBuilder {

    /** Creates a new {@code DefaultA2AAgentBuilder}. */
    public DefaultA2AAgentBuilder() {}

    @Override
    public <X> X build(
            Class<X> interfaceClass,
            String url,
            String outputKey,
            boolean async,
            boolean optional,
            String agentListenerName,
            Instance<Object> lookup) {
        return configure(interfaceClass, url, "", outputKey, async, agentListenerName, lookup)
                .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <X> X build(
            Class<X> interfaceClass,
            RegisterA2AAgent annotation,
            String url,
            String outputKey,
            Instance<Object> lookup) {
        String owner = "@RegisterA2AAgent on " + interfaceClass.getSimpleName();
        A2AClientBuilder<X> builder = configure(
                interfaceClass,
                url,
                CdiLookupHelper.resolveExpression(annotation.tenant()),
                outputKey,
                annotation.async(),
                annotation.agentListenerName(),
                lookup);
        if (annotation.resolutionTimeoutSeconds() != -1) {
            builder.resolutionTimeout(Duration.ofSeconds(annotation.resolutionTimeoutSeconds()));
        }
        Consumer<?> clientCustomizer =
                requireBean(lookup, annotation.clientCustomizerName(), Consumer.class, owner, "clientCustomizerName");
        if (clientCustomizer != null) {
            builder.clientCustomizer(clientCustomizer);
        }
        Supplier<Map<String, String>> agentCardHeaders =
                requireBean(lookup, annotation.agentCardHeadersName(), Supplier.class, owner, "agentCardHeadersName");
        if (agentCardHeaders != null) {
            builder.agentCardHeaders(agentCardHeaders);
        }
        A2AStreamingClientListener<?> streamingClientListener = requireBean(
                lookup,
                annotation.streamingClientListenerName(),
                A2AStreamingClientListener.class,
                owner,
                "streamingClientListenerName");
        if (streamingClientListener != null) {
            builder.streamingClientListener(streamingClientListener);
        }
        CommonAgentCreator.applyActivationCondition(
                builder::activationCondition,
                annotation.activationConditionName(),
                annotation.activationConditionDescription(),
                lookup);
        return builder.build();
    }

    private static <X> A2AClientBuilder<X> configure(
            Class<X> interfaceClass,
            String url,
            String tenant,
            String outputKey,
            boolean async,
            String agentListenerName,
            Instance<Object> lookup) {
        // Defensive: createForA2A already validates the URL before calling this builder,
        // but guard here so the SPI contract is self-contained for any external implementors.
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException(
                    "@RegisterA2AAgent on " + interfaceClass.getSimpleName() + ": 'a2aServerUrl' is required.");
        }
        A2AClientBuilder<X> builder = CdiLookupHelper.hasText(tenant)
                ? AgenticServices.a2aBuilder(url, tenant, interfaceClass)
                : AgenticServices.a2aBuilder(url, interfaceClass);
        if (outputKey != null && !outputKey.isBlank()) {
            builder.outputKey(outputKey);
        }
        builder.async(async);
        AgentListener listener = CdiLookupHelper.resolveSingle(lookup, AgentListener.class, agentListenerName);
        if (listener != null) {
            builder.listener(listener);
        }
        return builder;
    }

    /** Resolves the bean named by an attribute, failing when the name is set but no such bean exists. */
    private static <T> T requireBean(
            Instance<Object> lookup, String rawName, Class<T> rawType, String owner, String attribute) {
        String name = CdiLookupHelper.resolveExpression(rawName);
        if (!CdiLookupHelper.hasText(name)) {
            return null;
        }
        T bean = CdiLookupHelper.resolveByRawType(lookup, name, rawType);
        if (bean == null) {
            throw new IllegalArgumentException(owner + ": '" + attribute + "' names the bean '" + name
                    + "', which is not resolvable as a " + rawType.getSimpleName() + ".");
        }
        return bean;
    }
}
