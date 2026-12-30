package dev.langchain4j.cdi.aiservice;

import dev.langchain4j.cdi.spi.RegisterAIService;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.moderation.ModerationModel;
import dev.langchain4j.observability.api.listener.AiServiceListener;
import dev.langchain4j.observability.api.listener.AiServiceResponseReceivedListener;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.service.AiServices;
import jakarta.enterprise.inject.Instance;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.Instant;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Utility to build LangChain4j AiServices proxies from CDI beans and the @RegisterAIService metadata.
 *
 * <p>The method create() inspects the provided service interface for @RegisterAIService and tries to resolve optional
 * collaborating beans from the CDI container (by name or default): - ChatModel or StreamingChatModel - ContentRetriever
 * or RetrievalAugmentor (RetrievalAugmentor has priority) - ToolProvider and tools[] classes declared in the annotation
 * (both are applied when present; avoid overlapping tool names as LangChain4j will throw at runtime) - ChatMemory or
 * ChatMemoryProvider - ModerationModel - InputGuardrails and OutputGuardrails (by class or named CDI beans)
 *
 * <p>Only the components that are resolvable are wired into the AiServices builder.
 */
public class CommonAIServiceCreator {

    /** Utility class — not instantiable. */
    private CommonAIServiceCreator() {}

    private static final Logger LOGGER = Logger.getLogger(CommonAIServiceCreator.class.getName());

    /**
     * Create a LangChain4j AI service proxy for the given annotated interface.
     *
     * @param <X> the AI service interface type
     * @param lookup CDI Instance used to resolve named beans (models, tools, memories, etc.).
     * @param interfaceClass the AI service interface annotated with {@link dev.langchain4j.cdi.spi.RegisterAIService}.
     * @return a runtime proxy implementing the given interface.
     */
    public static <X> X create(Instance<Object> lookup, Class<X> interfaceClass) {
        RegisterAIService annotation = interfaceClass.getAnnotation(RegisterAIService.class);
        if (annotation == null) {
            throw new IllegalArgumentException(
                    "Interface " + interfaceClass.getName() + " must be annotated with @RegisterAIService");
        }
        String chatModelName = annotation.chatModelName();
        String streamingChatModelName = annotation.streamingChatModelName();
        // Instances
        Instance<ChatModel> chatModelInstance = resolveChatModel(lookup, chatModelName, streamingChatModelName);
        Instance<StreamingChatModel> streamingChatModel =
                CdiLookupHelper.getInstance(lookup, StreamingChatModel.class, streamingChatModelName);
        AiServiceSettings settings = AiServiceSettings.builder(lookup, interfaceClass.getSimpleName())
                .toolProviderName(annotation.toolProviderName())
                .toolProviderNames(annotation.toolProviderNames())
                .tools(CdiLookupHelper.resolveToolInstances(annotation.tools(), lookup))
                .toolArgumentsErrorHandlerName(annotation.toolArgumentsErrorHandlerName())
                .toolExecutionErrorHandlerName(annotation.toolExecutionErrorHandlerName())
                .toolSearchStrategyName(annotation.toolSearchStrategyName())
                .hallucinatedToolNameStrategyName(annotation.hallucinatedToolNameStrategyName())
                .inputGuardrailsConfigName(annotation.inputGuardrailsConfigName())
                .outputGuardrailsConfigName(annotation.outputGuardrailsConfigName())
                .toolInputGuardrails(annotation.toolInputGuardrails())
                .toolInputGuardrailNames(annotation.toolInputGuardrailNames())
                .toolOutputGuardrails(annotation.toolOutputGuardrails())
                .toolOutputGuardrailNames(annotation.toolOutputGuardrailNames())
                .toolInputGuardrailsConfigName(annotation.toolInputGuardrailsConfigName())
                .toolOutputGuardrailsConfigName(annotation.toolOutputGuardrailsConfigName())
                .systemMessageTransformerName(annotation.systemMessageTransformerName())
                .maxToolCallingRoundTrips(annotation.maxToolCallingRoundTrips())
                .executeToolsConcurrently(annotation.executeToolsConcurrently())
                .toolExecutorName(annotation.toolExecutorName())
                .resolve();

        AiServices<X> builder = AiServices.builder(interfaceClass);
        if (chatModelInstance != null && chatModelInstance.isResolvable()) {
            LOGGER.fine("ChatModel " + chatModelInstance.get());
            builder.chatModel(chatModelInstance.get());
        }
        if (streamingChatModel != null && streamingChatModel.isResolvable()) {
            LOGGER.fine("StreamingChatModel " + streamingChatModel.get());
            builder.streamingChatModel(streamingChatModel.get());
        }
        applyRetrieval(builder, lookup, annotation.contentRetrieverName(), annotation.retrievalAugmentorName());
        settings.applyTo(builder);
        Instance<ChatMemory> chatMemory =
                CdiLookupHelper.getInstance(lookup, ChatMemory.class, annotation.chatMemoryName());
        if (chatMemory != null && chatMemory.isResolvable()) {
            ChatMemory chatMemoryInstance = chatMemory.get();
            LOGGER.fine("ChatMemory " + chatMemoryInstance);
            builder.chatMemory(chatMemoryInstance);
        }

        Instance<ChatMemoryProvider> chatMemoryProvider =
                CdiLookupHelper.getInstance(lookup, ChatMemoryProvider.class, annotation.chatMemoryProviderName());
        if (chatMemoryProvider != null && chatMemoryProvider.isResolvable()) {
            LOGGER.fine("ChatMemoryProvider " + chatMemoryProvider.get());
            builder.chatMemoryProvider(chatMemoryProvider.get());
        }

        Instance<ModerationModel> moderationModelInstance =
                CdiLookupHelper.getInstance(lookup, ModerationModel.class, annotation.moderationModelName());
        if (moderationModelInstance != null && moderationModelInstance.isResolvable()) {
            LOGGER.fine("ModerationModel " + moderationModelInstance.get());
            builder.moderationModel(moderationModelInstance.get());
        }
        applyGuardrails(
                builder,
                lookup,
                annotation.inputGuardrails(),
                annotation.inputGuardrailNames(),
                annotation.outputGuardrails(),
                annotation.outputGuardrailNames(),
                interfaceClass.getSimpleName());
        registerNamedListeners(builder, lookup, annotation.listenerNames(), interfaceClass.getSimpleName());
        registerThinkingHandler(builder, interfaceClass);
        return builder.build();
    }

    /**
     * Gives an AI service its retrieval, from the names an annotation carries. For the AI services that are not
     * declared with {@link RegisterAIService} too.
     *
     * <p>An AI service takes a retrieval augmentor or a content retriever, not both: the augmentor wins.
     *
     * @param builder the builder of the AI service
     * @param lookup the CDI lookup
     * @param contentRetrieverName the name of a {@link ContentRetriever} bean, as in
     *     {@link RegisterAIService#contentRetrieverName()}
     * @param retrievalAugmentorName the name of a {@link RetrievalAugmentor} bean, as in
     *     {@link RegisterAIService#retrievalAugmentorName()}
     */
    public static void applyRetrieval(
            AiServices<?> builder,
            Instance<Object> lookup,
            String contentRetrieverName,
            String retrievalAugmentorName) {
        Instance<ContentRetriever> contentRetriever =
                CdiLookupHelper.getInstance(lookup, ContentRetriever.class, contentRetrieverName);
        Instance<RetrievalAugmentor> retrievalAugmentor =
                CdiLookupHelper.getInstance(lookup, RetrievalAugmentor.class, retrievalAugmentorName);
        if (retrievalAugmentor != null && retrievalAugmentor.isResolvable()) {
            LOGGER.fine("RetrievalAugmentor " + retrievalAugmentor.get());
            builder.retrievalAugmentor(retrievalAugmentor.get());
        } else if (contentRetriever != null && contentRetriever.isResolvable()) {
            LOGGER.fine("ContentRetriever " + contentRetriever.get());
            builder.contentRetriever(contentRetriever.get());
        }
    }

    /**
     * Gives an AI service its input and output guardrails, by class or by bean name as in
     * {@link RegisterAIService#inputGuardrails()} and {@link RegisterAIService#inputGuardrailNames()}. For the AI
     * services that are not declared with {@link RegisterAIService} too.
     *
     * @param builder the builder of the AI service
     * @param lookup the CDI lookup
     * @param inputGuardrails the classes of the input guardrails
     * @param inputGuardrailNames the bean names of the input guardrails, used when no class is given
     * @param outputGuardrails the classes of the output guardrails
     * @param outputGuardrailNames the bean names of the output guardrails, used when no class is given
     * @param ownerName what the guardrails are for, for the logs
     */
    public static void applyGuardrails(
            AiServices<?> builder,
            Instance<Object> lookup,
            Class<? extends InputGuardrail>[] inputGuardrails,
            String[] inputGuardrailNames,
            Class<? extends OutputGuardrail>[] outputGuardrails,
            String[] outputGuardrailNames,
            String ownerName) {
        List<InputGuardrail> resolvedInput =
                CdiLookupHelper.resolveInputGuardrails(lookup, inputGuardrails, inputGuardrailNames, ownerName);
        if (!resolvedInput.isEmpty()) {
            LOGGER.fine("InputGuardrails " + resolvedInput);
            builder.inputGuardrails(resolvedInput);
        }
        List<OutputGuardrail> resolvedOutput =
                CdiLookupHelper.resolveOutputGuardrails(lookup, outputGuardrails, outputGuardrailNames, ownerName);
        if (!resolvedOutput.isEmpty()) {
            LOGGER.fine("OutputGuardrails " + resolvedOutput);
            builder.outputGuardrails(resolvedOutput);
        }
    }

    /**
     * Registers the {@link AiServiceListener} beans named as in {@link RegisterAIService#listenerNames()}. A name that
     * resolves to no bean, or to a bean that is no listener, is skipped with a warning.
     *
     * @param builder the builder of the AI service
     * @param lookup the CDI lookup
     * @param listenerNames the bean names
     * @param ownerName what the listeners are for, for the logs
     */
    @SuppressWarnings({"unchecked"})
    public static void registerNamedListeners(
            AiServices<?> builder, Instance<Object> lookup, String[] listenerNames, String ownerName) {
        for (String name : listenerNames) {
            if (!CdiLookupHelper.hasText(name)) {
                continue;
            }
            Object resolved = CdiLookupHelper.resolveSingle(lookup, Object.class, name);
            if (resolved instanceof AiServiceListener listener) {
                LOGGER.fine(() -> "AiServiceListener '" + name + "' on " + ownerName);
                builder.registerListener(listener);
            } else if (resolved != null) {
                LOGGER.warning(
                        "Bean '" + name + "' on " + ownerName + " does not implement AiServiceListener — skipped");
            } else {
                LOGGER.warning("AiServiceListener '" + name + "' not resolvable for " + ownerName + " — skipped");
            }
        }
    }

    private static void registerThinkingHandler(AiServices<?> builder, Class<?> interfaceClass) {
        Method handler = findOnThinkingMethod(interfaceClass);
        if (handler == null) {
            return;
        }
        handler.setAccessible(true);
        Method thinkingMethod = handler;
        AiServiceResponseReceivedListener listener = event -> {
            String thinking = event.response().aiMessage().thinking();
            if (thinking == null || thinking.isBlank()) {
                return;
            }
            try {
                var ctx = event.invocationContext();
                ThinkingEmitted emitted = new DefaultThinkingEmitted(
                        thinking,
                        ctx != null ? ctx.methodName() : null,
                        interfaceClass,
                        ctx != null ? ctx.chatMemoryId() : null,
                        Instant.now());
                thinkingMethod.invoke(null, emitted);
            } catch (InvocationTargetException e) {
                LOGGER.log(
                        Level.WARNING,
                        "@OnThinking handler on " + interfaceClass.getSimpleName() + " failed: "
                                + e.getCause().getMessage());
            } catch (Exception e) {
                LOGGER.log(Level.WARNING, "@OnThinking handler on " + interfaceClass.getSimpleName() + " failed", e);
            }
        };
        LOGGER.fine(() -> "@OnThinking handler on " + interfaceClass.getSimpleName());
        builder.registerListener(listener);
    }

    private static Method findOnThinkingMethod(Class<?> interfaceClass) {
        Method handler = null;
        for (Method m : interfaceClass.getDeclaredMethods()) {
            if (m.getAnnotation(OnThinking.class) == null) {
                continue;
            }
            if (handler != null) {
                throw new IllegalArgumentException("Only one @OnThinking method is allowed on "
                        + interfaceClass.getName() + " but found both " + handler.getName() + " and " + m.getName());
            }
            if (!Modifier.isStatic(m.getModifiers())) {
                throw new IllegalArgumentException(
                        "@OnThinking method " + interfaceClass.getName() + "." + m.getName() + " must be static");
            }
            if (m.getReturnType() != void.class) {
                throw new IllegalArgumentException(
                        "@OnThinking method " + interfaceClass.getName() + "." + m.getName() + " must return void");
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length != 1 || !ThinkingEmitted.class.isAssignableFrom(params[0])) {
                throw new IllegalArgumentException("@OnThinking method " + interfaceClass.getName() + "." + m.getName()
                        + " must accept a single ThinkingEmitted parameter");
            }
            handler = m;
        }
        return handler;
    }

    /**
     * Resolve ChatModel with fallback to default if no named instance and no streaming model configured. If a named
     * ChatModel is not resolvable and no StreamingChatModel is configured, try to resolve the default ChatModel to
     * satisfy AiServices requirement.
     */
    private static Instance<ChatModel> resolveChatModel(
            Instance<Object> lookup, String chatModelName, String streamingChatModelName) {
        Instance<ChatModel> chatModelInstance = CdiLookupHelper.getInstance(lookup, ChatModel.class, chatModelName);

        // If neither ChatModel nor StreamingChatModel is configured, try default ChatModel
        if ((chatModelInstance == null || !chatModelInstance.isResolvable())
                && !CdiLookupHelper.hasText(streamingChatModelName)) {
            return lookup.select(ChatModel.class);
        }

        return chatModelInstance;
    }
}
