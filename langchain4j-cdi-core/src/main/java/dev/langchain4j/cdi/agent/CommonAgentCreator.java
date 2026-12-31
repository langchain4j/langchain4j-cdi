package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.aiservice.CdiLookupHelper.hasText;

import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.Agent.NoTypedKey;
import dev.langchain4j.agentic.AgenticServices;
import dev.langchain4j.agentic.agent.AgentBuilder;
import dev.langchain4j.agentic.agent.DecisionAgentBuilder;
import dev.langchain4j.agentic.agent.ErrorContext;
import dev.langchain4j.agentic.agent.ErrorRecoveryResult;
import dev.langchain4j.agentic.declarative.DeclarativeUtil;
import dev.langchain4j.agentic.declarative.PlannerSupplier;
import dev.langchain4j.agentic.declarative.TypedKey;
import dev.langchain4j.agentic.internal.AbstractServiceBuilder;
import dev.langchain4j.agentic.internal.AgentExecutor;
import dev.langchain4j.agentic.internal.AgentHelpers;
import dev.langchain4j.agentic.internal.AgentInvoker;
import dev.langchain4j.agentic.internal.AgentUtil;
import dev.langchain4j.agentic.internal.AgenticScopeOwner;
import dev.langchain4j.agentic.internal.InternalAgent;
import dev.langchain4j.agentic.internal.McpService;
import dev.langchain4j.agentic.internal.NonAiAgentInstance;
import dev.langchain4j.agentic.observability.AgentListener;
import dev.langchain4j.agentic.planner.AgentArgument;
import dev.langchain4j.agentic.planner.AgentCondition;
import dev.langchain4j.agentic.planner.AgentInstance;
import dev.langchain4j.agentic.planner.AgenticService;
import dev.langchain4j.agentic.planner.AgentsRegistry;
import dev.langchain4j.agentic.planner.Planner;
import dev.langchain4j.agentic.planner.PlannerBasedService;
import dev.langchain4j.agentic.scope.AgenticScope;
import dev.langchain4j.agentic.scope.AgenticScopeAccess;
import dev.langchain4j.agentic.scope.AgenticScopeRegistry;
import dev.langchain4j.agentic.scope.DefaultAgenticScope;
import dev.langchain4j.agentic.supervisor.SupervisorAgentService;
import dev.langchain4j.agentic.workflow.ConditionalAgentService;
import dev.langchain4j.agentic.workflow.HumanInTheLoop;
import dev.langchain4j.agentic.workflow.LoopAgentService;
import dev.langchain4j.agentic.workflow.ParallelAgentService;
import dev.langchain4j.agentic.workflow.ParallelMapperService;
import dev.langchain4j.agentic.workflow.SequentialAgentService;
import dev.langchain4j.cdi.agent.spi.SubAgentExecutorProvider;
import dev.langchain4j.cdi.aiservice.AiServiceSettings;
import dev.langchain4j.cdi.aiservice.CdiLookupHelper;
import dev.langchain4j.cdi.spi.RegisterA2AAgent;
import dev.langchain4j.cdi.spi.RegisterConditionalAgent;
import dev.langchain4j.cdi.spi.RegisterDecisionAgent;
import dev.langchain4j.cdi.spi.RegisterHumanInTheLoopAgent;
import dev.langchain4j.cdi.spi.RegisterLoopAgent;
import dev.langchain4j.cdi.spi.RegisterMcpClientAgent;
import dev.langchain4j.cdi.spi.RegisterParallelAgent;
import dev.langchain4j.cdi.spi.RegisterParallelMapperAgent;
import dev.langchain4j.cdi.spi.RegisterPlannerAgent;
import dev.langchain4j.cdi.spi.RegisterRegistryAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.cdi.spi.RegisterSupervisorAgent;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.guardrail.InputGuardrail;
import dev.langchain4j.guardrail.OutputGuardrail;
import dev.langchain4j.guardrail.ToolInputGuardrail;
import dev.langchain4j.guardrail.ToolOutputGuardrail;
import dev.langchain4j.guardrail.config.InputGuardrailsConfig;
import dev.langchain4j.guardrail.config.OutputGuardrailsConfig;
import dev.langchain4j.guardrail.config.ToolInputGuardrailsConfig;
import dev.langchain4j.guardrail.config.ToolOutputGuardrailsConfig;
import dev.langchain4j.invocation.InvocationContext;
import dev.langchain4j.memory.ChatMemory;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.model.decision.DecisionModel;
import dev.langchain4j.model.decision.request.DecisionRequestParameters;
import dev.langchain4j.rag.RetrievalAugmentor;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.decision.ThresholdProvider;
import dev.langchain4j.service.tool.ToolArgumentsErrorHandler;
import dev.langchain4j.service.tool.ToolExecutionErrorHandler;
import dev.langchain4j.service.tool.ToolProvider;
import dev.langchain4j.service.tool.search.ToolSearchStrategy;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.lang.reflect.Type;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Utility to build LangChain4j agent proxies from CDI beans and agent stereotype annotation metadata.
 *
 * <p>Supports all 11 per-topology agent stereotype annotations: {@link RegisterSimpleAgent},
 * {@link RegisterSequenceAgent}, {@link RegisterLoopAgent}, {@link RegisterParallelAgent},
 * {@link RegisterParallelMapperAgent}, {@link RegisterConditionalAgent}, {@link RegisterSupervisorAgent},
 * {@link RegisterPlannerAgent}, {@link RegisterA2AAgent}, {@link RegisterMcpClientAgent}, and
 * {@link RegisterHumanInTheLoopAgent}.
 */
public class CommonAgentCreator {

    /** Utility class — not instantiable. */
    private CommonAgentCreator() {}

    private static final Logger LOGGER = Logger.getLogger(CommonAgentCreator.class.getName());

    /** CDI bean name prefix for agents that have no explicit name set in their annotation. */
    public static final String AGENT_BEAN_NAME_PREFIX = "registeredAgent-";

    /** The composed topologies, with the name LangChain4j gives to an agent that has none. */
    private static final Map<Class<? extends Annotation>, String> COMPOSED_AGENT_DEFAULT_NAMES = Map.of(
            RegisterSequenceAgent.class, "Sequential",
            RegisterLoopAgent.class, "Loop",
            RegisterParallelAgent.class, "Parallel",
            RegisterParallelMapperAgent.class, "ParallelMapper",
            RegisterConditionalAgent.class, "Conditional",
            RegisterSupervisorAgent.class, "Supervisor",
            RegisterPlannerAgent.class, "Planner");

    private static final String AGENT_TOSTRING_PREFIX = "Agent[";

    static <X> Function<InternalAgent, Object> cdiAgentInstanceFactory(
            Class<X> interfaceClass, Class<?>... extraInterfaces) {
        return internalAgent -> {
            InvocationHandler handler = (InvocationHandler) internalAgent;
            Set<Class<?>> interfaces = new LinkedHashSet<>();
            for (Class<?> iface : AgentBuilder.interfacesToImplement(interfaceClass)) {
                interfaces.add(iface);
            }
            interfaces.add(AgenticScopeAccess.class);
            for (Class<?> extra : extraInterfaces) {
                interfaces.add(extra);
            }
            return Proxy.newProxyInstance(interfaceClass.getClassLoader(), interfaces.toArray(Class[]::new), handler);
        };
    }

    /**
     * Creates a JDK proxy that implements the agent's user interface plus the standard framework interfaces and any
     * extra interfaces. Used only for HITL agents, which need the additional {@link HumanInTheLoopHolder} marker
     * interface so that {@link #toAgentExecutor} can retrieve the underlying {@link HumanInTheLoop} spec.
     * {@link AgentUtil#buildAgent} cannot be used here because it accepts no extra interfaces.
     *
     * <p>All other proxy creation paths delegate to {@link AgentUtil#buildAgent} (simple-agent proxies) or to
     * {@link #cdiAgentInstanceFactory} (CDI-managed {@code @Agent} proxies).
     */
    @SuppressWarnings("unchecked")
    static <X> X createAgentProxy(Class<X> interfaceClass, InvocationHandler handler, Class<?>... extraInterfaces) {
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        interfaces.add(interfaceClass);
        interfaces.add(InternalAgent.class);
        interfaces.add(AgenticScopeOwner.class);
        interfaces.add(AgenticScopeAccess.class);
        for (Class<?> extra : extraInterfaces) {
            interfaces.add(extra);
        }
        return (X) Proxy.newProxyInstance(interfaceClass.getClassLoader(), interfaces.toArray(Class[]::new), handler);
    }

    /**
     * Creates an agent proxy for the given interface by inspecting its topology annotation.
     *
     * @param <X> the agent interface type
     * @param lookup CDI lookup instance for resolving dependencies
     * @param interfaceClass the annotated agent interface
     * @return a proxy implementing the agent interface and standard framework interfaces
     */
    public static <X> X create(Instance<Object> lookup, Class<X> interfaceClass) {
        warnIfSummarizedContextIgnored(interfaceClass);

        RegisterSimpleAgent simple = interfaceClass.getAnnotation(RegisterSimpleAgent.class);
        if (simple != null) return createForSimple(lookup, interfaceClass, simple);

        RegisterSequenceAgent sequence = interfaceClass.getAnnotation(RegisterSequenceAgent.class);
        if (sequence != null) return createForSequence(lookup, interfaceClass, sequence);

        RegisterLoopAgent loop = interfaceClass.getAnnotation(RegisterLoopAgent.class);
        if (loop != null) return createForLoop(lookup, interfaceClass, loop);

        RegisterParallelAgent parallel = interfaceClass.getAnnotation(RegisterParallelAgent.class);
        if (parallel != null) return createForParallel(lookup, interfaceClass, parallel);

        RegisterParallelMapperAgent mapper = interfaceClass.getAnnotation(RegisterParallelMapperAgent.class);
        if (mapper != null) return createForParallelMapper(lookup, interfaceClass, mapper);

        RegisterConditionalAgent conditional = interfaceClass.getAnnotation(RegisterConditionalAgent.class);
        if (conditional != null) return createForConditional(lookup, interfaceClass, conditional);

        RegisterSupervisorAgent supervisor = interfaceClass.getAnnotation(RegisterSupervisorAgent.class);
        if (supervisor != null) return createForSupervisor(lookup, interfaceClass, supervisor);

        RegisterPlannerAgent planner = interfaceClass.getAnnotation(RegisterPlannerAgent.class);
        if (planner != null) return createForPlanner(lookup, interfaceClass, planner);

        RegisterA2AAgent a2a = interfaceClass.getAnnotation(RegisterA2AAgent.class);
        if (a2a != null) return createForA2A(lookup, interfaceClass, a2a);

        RegisterMcpClientAgent mcp = interfaceClass.getAnnotation(RegisterMcpClientAgent.class);
        if (mcp != null) return createForMcpClient(lookup, interfaceClass, mcp);

        RegisterHumanInTheLoopAgent hitl = interfaceClass.getAnnotation(RegisterHumanInTheLoopAgent.class);
        if (hitl != null) return createForHumanInTheLoop(lookup, interfaceClass, hitl);

        RegisterDecisionAgent decision = interfaceClass.getAnnotation(RegisterDecisionAgent.class);
        if (decision != null) return createForDecision(lookup, interfaceClass, decision);

        RegisterRegistryAgent registry = interfaceClass.getAnnotation(RegisterRegistryAgent.class);
        if (registry != null) return createForRegistry(interfaceClass, registry);

        throw new IllegalArgumentException("Interface " + interfaceClass.getName()
                + " must be annotated with a per-topology stereotype"
                + " (@RegisterSimpleAgent, @RegisterLoopAgent, etc.)");
    }

    /**
     * Releases what an agent created by {@link #create} holds, to be called when the container destroys its bean
     * instance: the agentic scope bound to the instance is deleted, with the chat memories its sub-agents hold for it.
     * A failure is logged, since the destruction of the other beans of the context must go on.
     *
     * @param interfaceClass the annotated agent interface
     * @param agent the agent that {@link #create} returned, not a proxy put around it to apply interceptors
     */
    public static void destroy(Class<?> interfaceClass, Object agent) {
        AgentAnnotationMeta meta = AgentAnnotationMeta.detect(interfaceClass);
        // only the composed agents have an agentic scope of their own: the others refuse to give a registry
        if (meta == null
                || !COMPOSED_AGENT_DEFAULT_NAMES.containsKey(meta.annotationClass())
                || !InstanceAgenticScope.isBoundTo(meta.scope())) {
            return;
        }
        try {
            InstanceAgenticScope.delete(agent);
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "The agentic scope of a destroyed agent could not be deleted", e);
        }
    }

    /**
     * Only the prompt of an AI agent, a simple agent with an {@code @Agent} method, can receive a summarized context:
     * on the other topologies the attribute is deprecated and has no effect.
     */
    private static void warnIfSummarizedContextIgnored(Class<?> interfaceClass) {
        AgentAnnotationMeta meta = AgentAnnotationMeta.detect(interfaceClass);
        if (meta == null || meta.rawSummarizedContext().length == 0) {
            return;
        }
        if (meta.annotationClass() != RegisterSimpleAgent.class) {
            LOGGER.log(
                    Level.WARNING,
                    "summarizedContext is ignored on {0}: only an @RegisterSimpleAgent with an @Agent method can use it",
                    interfaceClass.getName());
        } else if (!hasAgentEntryMethod(interfaceClass)) {
            LOGGER.log(
                    Level.WARNING,
                    "summarizedContext is ignored on {0}: it needs an entry method annotated with @Agent",
                    interfaceClass.getName());
        }
    }

    /**
     * Whether the agent created for the interface gives access to its chat memories: a simple agent with an
     * {@code @Agent} method. Its bean must then have the type {@link dev.langchain4j.service.memory.ChatMemoryAccess},
     * or the client proxy hides it and the chat memory of the agent is not deleted with the agentic scope it was
     * created for.
     *
     * @param interfaceClass the annotated agent interface
     * @return {@code true} if the created agent is a {@code ChatMemoryAccess}
     */
    public static boolean hasChatMemoryAccess(Class<?> interfaceClass) {
        return interfaceClass.isAnnotationPresent(RegisterSimpleAgent.class) && hasAgentEntryMethod(interfaceClass);
    }

    private static boolean hasAgentEntryMethod(Class<?> interfaceClass) {
        Method entryMethod = findEntryMethod(interfaceClass);
        return entryMethod != null && entryMethod.isAnnotationPresent(Agent.class);
    }

    // =========================================================================
    // createForXxx — per-topology dispatchers
    // =========================================================================

    @SuppressWarnings("unchecked")
    private static <X> X createForSimple(Instance<Object> lookup, Class<X> interfaceClass, RegisterSimpleAgent ann) {
        ChatModel chatModel = CdiLookupHelper.resolveSingle(lookup, ChatModel.class, ann.chatModelName());
        StreamingChatModel streamingChatModel =
                CdiLookupHelper.resolveSingle(lookup, StreamingChatModel.class, ann.streamingChatModelName());

        List<Object> helpers = resolveHelpers(lookup, ann.helperNames(), interfaceClass);
        Method entryMethod = findEntryMethod(interfaceClass);
        if (entryMethod != null && entryMethod.isAnnotationPresent(Agent.class)) {
            return AgenticServices.createAgenticSystem(
                    interfaceClass,
                    chatModel,
                    AgenticServices.AgentConfigurator.builder()
                            .configurator(ctx -> {
                                var builder = ctx.agentBuilder();
                                if (streamingChatModel != null) {
                                    builder.streamingChatModel(streamingChatModel);
                                }
                                AgentComponents.resolve(ann, lookup, interfaceClass)
                                        .applyTo(builder);
                                String resolvedName = CdiLookupHelper.resolveExpression(ann.name());
                                if (hasText(resolvedName)) {
                                    builder.name(resolvedName);
                                }
                                String resolvedDescription = CdiLookupHelper.resolveExpression(ann.description());
                                if (hasText(resolvedDescription)) {
                                    builder.description(resolvedDescription);
                                }
                                if (ann.typedOutputKey() != Agent.NoTypedKey.class) {
                                    warnIfBothOutputKeysSet(ann.outputKey(), ann.typedOutputKey());
                                    builder.outputKey(ann.typedOutputKey());
                                } else {
                                    String resolvedOutputKey = CdiLookupHelper.resolveExpression(ann.outputKey());
                                    if (hasText(resolvedOutputKey)) {
                                        builder.outputKey(resolvedOutputKey);
                                    }
                                }
                                builder.async(ann.async());
                                builder.optional(ann.optional());
                                applySummarizedContext(builder::summarizedContext, ann.summarizedContext());
                                applyListener(builder::listener, ann.agentListenerName(), lookup);
                                applyActivationCondition(
                                        builder::activationCondition,
                                        ann.activationConditionName(),
                                        ann.activationConditionDescription(),
                                        lookup);
                                applyHook(
                                        builder::context,
                                        ann.contextName(),
                                        Function.class,
                                        "contextName",
                                        "Function<AgenticScope, String>",
                                        lookup);
                            })
                            .subAgentResolver(agentClass -> {
                                Instance<?> instance = lookup.select(agentClass);
                                return instance.isResolvable() ? instance.get() : null;
                            })
                            .agentInstanceFactory(cdiAgentInstanceFactory(interfaceClass))
                            .helperObjectsResolver(agentClass -> agentClass == interfaceClass ? helpers : List.of())
                            .build());
        }
        if (!helpers.isEmpty()) {
            LOGGER.log(
                    Level.WARNING,
                    "helperNames is ignored on {0}: helper objects need an entry method annotated with @Agent",
                    interfaceClass.getName());
        }
        if (hasText(ann.contextName())) {
            LOGGER.log(
                    Level.WARNING,
                    "contextName is ignored on {0}: it needs an entry method annotated with @Agent",
                    interfaceClass.getName());
        }

        X aiService = buildAiServiceForSimple(interfaceClass, ann, chatModel, streamingChatModel, lookup);
        String description = CdiLookupHelper.resolveExpression(ann.description());
        if (!hasText(description)) description = "";
        String outputKey = resolveOutputKey(ann.typedOutputKey(), ann.outputKey());
        if (!hasText(outputKey)) outputKey = "";
        AgentListener listener = CdiLookupHelper.resolveSingle(lookup, AgentListener.class, ann.agentListenerName());
        AgentCondition activationCondition =
                resolveActivationCondition(ann.activationConditionName(), ann.activationConditionDescription(), lookup);
        NonAiAgentInstance agentInstance = buildNonAiAgentInstance(
                interfaceClass,
                entryMethod,
                ann.name(),
                description,
                outputKey,
                ann.async(),
                ann.optional(),
                listener,
                activationCondition);
        InvocationHandler handler = (proxy, method, args) -> {
            Class<?> declaringClass = method.getDeclaringClass();
            if (declaringClass == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> AGENT_TOSTRING_PREFIX + agentInstance.name() + "]";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> method.invoke(aiService, args);
                };
            }
            // InternalAgent extends AgentInstance, so methods declared on AgentInstance (name,
            // outputKey, etc.) have declaringClass == AgentInstance. The reversed direction
            // "declaringClass.isAssignableFrom(InternalAgent.class)" returns true for both
            // InternalAgent and its supertypes, routing the full internal-method hierarchy here.
            if (declaringClass.isAssignableFrom(InternalAgent.class)) {
                return method.invoke(agentInstance, args);
            }
            // Simple AI-service agents have no planner scope. When AgentExecutor calls
            // withAgenticScope() via the Weld scope proxy (which now exposes AgenticScopeOwner),
            // return this proxy unchanged so execution continues without binding a child scope.
            if (AgenticScopeOwner.class.isAssignableFrom(declaringClass)) {
                return method.getName().equals("withAgenticScope") ? proxy : null;
            }
            return method.invoke(aiService, args);
        };
        return AgentUtil.buildAgent(interfaceClass, handler);
    }

    private static <X> X buildAiServiceForSimple(
            Class<X> interfaceClass,
            RegisterSimpleAgent ann,
            ChatModel chatModel,
            StreamingChatModel streamingChatModel,
            Instance<Object> lookup) {
        AiServices<X> builder = AiServices.builder(interfaceClass);
        if (chatModel != null) {
            builder.chatModel(chatModel);
        }
        if (streamingChatModel != null) {
            builder.streamingChatModel(streamingChatModel);
        }
        AgentComponents.resolve(ann, lookup, interfaceClass).applyTo(builder);
        return builder.build();
    }

    private static <X> X createForSequence(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterSequenceAgent ann) {
        SequentialAgentService<X> sequenceBuilder =
                withHelpers(AgenticServices.sequenceBuilder(interfaceClass), lookup, ann.helperNames(), interfaceClass);
        return buildComposed(sequenceBuilder, ComposedAgentSettings.of(ann), lookup);
    }

    private static <X> X createForLoop(Instance<Object> lookup, Class<X> interfaceClass, RegisterLoopAgent ann) {
        LoopAgentService<X> loopBuilder =
                withHelpers(AgenticServices.loopBuilder(interfaceClass), lookup, ann.helperNames(), interfaceClass);
        loopBuilder.maxIterations(ann.maxIterations());
        applyLoopExitCondition(
                loopBuilder,
                ann.exitConditionName(),
                ann.exitConditionDescription(),
                ann.testAfterEachIteration(),
                lookup);
        return buildComposed(loopBuilder, ComposedAgentSettings.of(ann), lookup);
    }

    private static <X> X createForParallel(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterParallelAgent ann) {
        ParallelAgentService<X> parallelBuilder =
                withHelpers(AgenticServices.parallelBuilder(interfaceClass), lookup, ann.helperNames(), interfaceClass);
        applyExecutor(parallelBuilder::executor, ann.executorName(), lookup);
        return buildComposed(parallelBuilder, ComposedAgentSettings.of(ann), lookup);
    }

    private static <X> X createForParallelMapper(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterParallelMapperAgent ann) {
        String itemsKey = CdiLookupHelper.resolveExpression(ann.itemsKey());
        if (!hasText(itemsKey)) {
            throw new IllegalArgumentException(
                    "@RegisterParallelMapperAgent on " + interfaceClass.getSimpleName() + ": 'itemsKey' is required.");
        }
        ParallelMapperService<X> mapperBuilder = withHelpers(
                AgenticServices.parallelMapperBuilder(interfaceClass), lookup, ann.helperNames(), interfaceClass);
        mapperBuilder.itemsProvider(itemsKey);
        applyExecutor(mapperBuilder::executor, ann.executorName(), lookup);
        return buildComposed(mapperBuilder, ComposedAgentSettings.of(ann), lookup);
    }

    private static <X> X createForConditional(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterConditionalAgent ann) {
        ConditionalAgentService<X> conditionalBuilder = withHelpers(
                AgenticServices.conditionalBuilder(interfaceClass), lookup, ann.helperNames(), interfaceClass);
        boolean conditionalSubAgents = ann.conditionNames().length > 0;
        if (!conditionalSubAgents && hasText(ann.otherwiseSubAgentName())) {
            throw new IllegalArgumentException("@RegisterConditionalAgent on " + interfaceClass.getSimpleName()
                    + ": 'otherwiseSubAgentName' requires 'conditionNames'.");
        }
        if (conditionalSubAgents) {
            applyConditionalSubAgents(conditionalBuilder, ann, interfaceClass, lookup);
        }
        ComposedAgentSettings settings = ComposedAgentSettings.of(ann);
        // the sub-agents with a condition are already added
        return buildComposed(
                conditionalBuilder,
                conditionalSubAgents ? settings.withSubAgentNames(new String[0]) : settings,
                lookup);
    }

    /** Adds each sub-agent of a conditional agent with the condition bean named at the same index. */
    @SuppressWarnings("unchecked")
    private static <X> void applyConditionalSubAgents(
            ConditionalAgentService<X> builder,
            RegisterConditionalAgent ann,
            Class<?> interfaceClass,
            Instance<Object> lookup) {
        String owner = "@RegisterConditionalAgent on " + interfaceClass.getSimpleName();
        String[] subAgentNames = ann.subAgentNames();
        String[] conditionNames = ann.conditionNames();
        String[] descriptions = ann.conditionDescriptions();
        if (conditionNames.length != subAgentNames.length) {
            throw new IllegalArgumentException(owner + ": 'conditionNames' must have one entry per sub-agent ("
                    + subAgentNames.length + "), but has " + conditionNames.length + ".");
        }
        if (descriptions.length > 0 && descriptions.length != conditionNames.length) {
            throw new IllegalArgumentException(owner + ": 'conditionDescriptions' must have one entry per condition ("
                    + conditionNames.length + "), but has " + descriptions.length + ".");
        }
        List<Predicate<AgenticScope>> conditions = new ArrayList<>();
        for (int i = 0; i < subAgentNames.length; i++) {
            Predicate<AgenticScope> condition = scope -> true;
            String conditionName = CdiLookupHelper.resolveExpression(conditionNames[i]);
            if (hasText(conditionName)) {
                condition = (Predicate<AgenticScope>) resolveParameterizedBean(lookup, conditionName, Predicate.class);
                if (condition == null) {
                    throw new IllegalArgumentException(
                            owner + ": condition '" + conditionName + "' is not resolvable as a Predicate.");
                }
            }
            List<Object> subAgent = resolveSubAgents(lookup, new String[] {subAgentNames[i]});
            if (subAgent.isEmpty()) {
                continue;
            }
            conditions.add(condition);
            String description = descriptions.length > 0 ? CdiLookupHelper.resolveExpression(descriptions[i]) : null;
            if (hasText(description)) {
                builder.subAgents(description, condition, subAgent.get(0));
            } else {
                builder.subAgents(condition, subAgent.get(0));
            }
        }
        List<Object> otherwise = resolveSubAgents(lookup, new String[] {ann.otherwiseSubAgentName()});
        if (!otherwise.isEmpty()) {
            builder.subAgents(
                    "none of the other conditions is true",
                    scope -> conditions.stream().noneMatch(condition -> condition.test(scope)),
                    otherwise.get(0));
        }
    }

    private static <X> X createForSupervisor(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterSupervisorAgent ann) {
        ChatModel chatModel = CdiLookupHelper.resolveSingle(lookup, ChatModel.class, ann.chatModelName());
        SupervisorAgentService<X> builder = withHelpers(
                AgenticServices.supervisorBuilder(interfaceClass), lookup, ann.helperNames(), interfaceClass);
        if (chatModel != null) {
            builder.chatModel(chatModel);
        }
        ChatMemoryProvider chatMemoryProvider =
                CdiLookupHelper.resolveSingle(lookup, ChatMemoryProvider.class, ann.chatMemoryProviderName());
        if (chatMemoryProvider != null) {
            builder.chatMemoryProvider(InstanceAgenticScope.bound(chatMemoryProvider, interfaceClass));
        }
        builder.maxAgentsInvocations(ann.maxAgentsInvocations());
        builder.contextGenerationStrategy(ann.supervisorContextStrategy());
        builder.responseStrategy(ann.supervisorResponseStrategy());
        String supervisorContext = CdiLookupHelper.resolveExpression(ann.supervisorContext());
        if (hasText(supervisorContext)) {
            builder.supervisorContext(supervisorContext);
        }
        ComposedAgentSettings settings = ComposedAgentSettings.of(ann);
        // the supervisor builder has no outputKey(Class): a typed output key is set by its name
        configureCommonFields(
                builder::subAgents,
                builder::name,
                builder::description,
                builder::outputKey,
                null,
                settings.name(),
                settings.description(),
                resolveOutputKey(settings.typedOutputKey(), settings.outputKey()),
                Agent.NoTypedKey.class,
                resolveSubAgents(lookup, settings.subAgentNames()));
        InstanceAgenticScope.OwnedMemoryId ownedMemoryId = applyComposedSettings(
                settings,
                builder,
                builder::compensateOnError,
                builder::listener,
                builder::errorHandler,
                builder::output,
                builder::beforeCall,
                builder::activationCondition,
                lookup);
        applyHook(
                builder::requestGenerator,
                ann.requestGeneratorName(),
                Function.class,
                "requestGeneratorName",
                "Function<AgenticScope, String>",
                lookup);
        return InstanceAgenticScope.attach(builder.build(), ownedMemoryId);
    }

    private static <X> X createForPlanner(Instance<Object> lookup, Class<X> interfaceClass, RegisterPlannerAgent ann) {
        List<Object> helpers = resolveHelpers(lookup, ann.helperNames(), interfaceClass);
        if (!hasText(ann.plannerName()) && !hasPlannerSupplierMethod(interfaceClass, helpers)) {
            throw new IllegalArgumentException("@RegisterPlannerAgent on " + interfaceClass.getSimpleName()
                    + ": either 'plannerName' must be set, or the interface must declare a static"
                    + " @PlannerSupplier method, or one of its helpers a @PlannerSupplier method.");
        }
        PlannerBasedService<X> plannerBuilder = withHelpers(AgenticServices.plannerBuilder(interfaceClass), helpers);
        applyPlanner(plannerBuilder, ann.plannerName(), interfaceClass, lookup);
        return buildComposed(plannerBuilder, ComposedAgentSettings.of(ann), lookup);
    }

    private static <X> X createForA2A(Instance<Object> lookup, Class<X> interfaceClass, RegisterA2AAgent ann) {
        String url = CdiLookupHelper.resolveExpression(ann.a2aServerUrl());
        if (!hasText(url)) {
            throw new IllegalArgumentException(
                    "@RegisterA2AAgent on " + interfaceClass.getSimpleName() + ": 'a2aServerUrl' is required.");
        }
        String outputKey = resolveOutputKey(ann.typedOutputKey(), ann.outputKey());
        X a2aAgent = loadA2ABuilder().build(interfaceClass, ann, url, outputKey, lookup);
        return wrapWithAgenticScope(interfaceClass, a2aAgent);
    }

    private static <X> X createForMcpClient(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterMcpClientAgent ann) {
        String clientName = CdiLookupHelper.resolveExpression(ann.mcpClientName());
        if (!hasText(clientName)) {
            throw new IllegalArgumentException(
                    "@RegisterMcpClientAgent on " + interfaceClass.getSimpleName() + ": 'mcpClientName' is required.");
        }
        String toolName = CdiLookupHelper.resolveExpression(ann.mcpToolName());
        if (!hasText(toolName)) {
            throw new IllegalArgumentException(
                    "@RegisterMcpClientAgent on " + interfaceClass.getSimpleName() + ": 'mcpToolName' is required.");
        }
        Instance<Object> clientInstance = lookup.select(Object.class, NamedLiteral.of(clientName));
        if (!clientInstance.isResolvable()) {
            throw new IllegalStateException("@RegisterMcpClientAgent on " + interfaceClass.getSimpleName()
                    + ": MCP client bean '" + clientName + "' is not resolvable.");
        }
        // The bean is looked up as Object, so the framework checks the actual instance when the client is first used
        var builder = McpService.get().mcpBuilder(clientInstance::get, Object.class, interfaceClass);
        builder.toolName(toolName);
        if (ann.resolutionTimeoutSeconds() != -1) {
            builder.resolutionTimeout(Duration.ofSeconds(ann.resolutionTimeoutSeconds()));
        }
        if (ann.mcpInputKeys().length > 0) {
            builder.inputKeys(ann.mcpInputKeys());
        }
        String outputKey = resolveOutputKey(ann.typedOutputKey(), ann.outputKey());
        if (hasText(outputKey)) {
            builder.outputKey(outputKey);
        }
        builder.async(ann.async());
        AgentListener listener = CdiLookupHelper.resolveSingle(lookup, AgentListener.class, ann.agentListenerName());
        if (listener != null) {
            builder.listener(listener);
        }
        applyActivationCondition(
                builder::activationCondition,
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                lookup);
        return wrapWithAgenticScope(interfaceClass, builder.build());
    }

    private static <X> X createForHumanInTheLoop(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterHumanInTheLoopAgent ann) {
        HumanInTheLoop.HumanInTheLoopBuilder builder = AgenticServices.humanInTheLoopBuilder();
        String askUserMethodName = CdiLookupHelper.resolveExpression(ann.askUser());
        Method askUserMethod = findAskUserMethodOnInterface(interfaceClass, askUserMethodName);
        builder.responseProvider(scope -> {
            try {
                return askUserMethod.invoke(null, scope);
            } catch (Exception e) {
                Throwable cause = e instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null
                        ? ite.getCause()
                        : e;
                if (cause instanceof RuntimeException re) throw re;
                if (cause instanceof Error err) throw err;
                throw new RuntimeException(cause);
            }
        });
        String outputKey = resolveOutputKey(ann.typedOutputKey(), ann.outputKey());
        if (hasText(outputKey)) {
            builder.outputKey(outputKey);
        }
        String description = CdiLookupHelper.resolveExpression(ann.description());
        if (hasText(description)) {
            builder.description(description);
        }
        builder.async(ann.async());
        AgentListener listener = CdiLookupHelper.resolveSingle(lookup, AgentListener.class, ann.agentListenerName());
        if (listener != null) {
            builder.listener(listener);
        }
        applyActivationCondition(
                builder::activationCondition,
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                lookup);
        HumanInTheLoop spec = builder.build();
        Method entryMethod = findEntryMethod(interfaceClass);
        NonAiAgentInstance agentInstance = buildNonAiAgentInstance(
                interfaceClass,
                entryMethod,
                ann.name(),
                description,
                outputKey,
                ann.async(),
                ann.optional(),
                listener,
                spec.activationCondition());
        InvocationHandler handler = (proxy, method, args) -> {
            Class<?> declaringClass = method.getDeclaringClass();
            if (declaringClass == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> AGENT_TOSTRING_PREFIX + agentInstance.name() + "]";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> method.invoke(spec, args);
                };
            }
            if (HumanInTheLoopHolder.class.isAssignableFrom(declaringClass)) {
                return spec;
            }
            if (declaringClass.isAssignableFrom(InternalAgent.class)) {
                return method.invoke(agentInstance, args);
            }
            if (AgenticScopeOwner.class.isAssignableFrom(declaringClass)) {
                return method.getName().equals("withAgenticScope") ? proxy : null;
            }
            throw new UnsupportedOperationException(
                    "HUMAN_IN_THE_LOOP agents must be invoked through the agentic system");
        };
        return createAgentProxy(interfaceClass, handler, HumanInTheLoopHolder.class);
    }

    private static <X> X createForDecision(
            Instance<Object> lookup, Class<X> interfaceClass, RegisterDecisionAgent ann) {
        ThresholdProvider thresholdProvider =
                CdiLookupHelper.resolveSingle(lookup, ThresholdProvider.class, ann.thresholdProviderName());
        if (!Double.isNaN(ann.threshold()) && thresholdProvider != null) {
            throw new IllegalArgumentException(
                    "Only one of threshold and thresholdProvider can be set for the decision agent '" + ann.name()
                            + "'");
        }

        List<Object> helpers = resolveHelpers(lookup, ann.helperNames(), interfaceClass);
        DecisionAgentBuilder<X> builder;
        if (helpers.isEmpty()) {
            builder = AgenticServices.decisionAgentBuilder(interfaceClass);
        } else {
            builder = DecisionAgentBuilder.withoutDeclarativeConfiguration(interfaceClass);
            DeclarativeUtil.configureDecisionAgent(
                    interfaceClass,
                    builder,
                    AgenticServices.AgentConfigurator.builder()
                            .helperObjectsResolver(agentClass -> helpers)
                            .build());
        }
        DecisionModel decisionModel =
                CdiLookupHelper.resolveSingle(lookup, DecisionModel.class, ann.decisionModelName());
        if (decisionModel != null) {
            builder.decisionModel(decisionModel);
        } else if (!builder.hasDecisionModel()) {
            throw new IllegalArgumentException(
                    "A decision model is required for the decision agent '" + ann.name() + "'");
        }

        builder.async(ann.async())
                .description(ann.description())
                .name(ann.name())
                .optional(ann.optional())
                .outputKey(ann.outputKey());
        if (thresholdProvider != null) {
            builder.thresholdProvider(thresholdProvider);
        } else if (!Double.isNaN(ann.threshold())) {
            builder.threshold(ann.threshold());
        }
        if (ann.typedOutputKey() != NoTypedKey.class) builder.outputKey(ann.typedOutputKey());
        applyHook(
                builder::requestParameters,
                ann.requestParametersName(),
                DecisionRequestParameters.class,
                "requestParametersName",
                "DecisionRequestParameters",
                lookup);
        applyListener(builder::listener, ann.agentListenerName(), lookup);
        applyActivationCondition(
                builder::activationCondition,
                ann.activationConditionName(),
                ann.activationConditionDescription(),
                lookup);
        return builder.build();
    }

    private static <X> X createForRegistry(Class<X> interfaceClass, RegisterRegistryAgent ann) {
        AgentInstance agent = registryAgent(interfaceClass, ann);
        InvocationHandler handler = (proxy, method, args) -> {
            Class<?> declaringClass = method.getDeclaringClass();
            if (declaringClass == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> AGENT_TOSTRING_PREFIX + agent.name() + "]";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> method.invoke(agent, args);
                };
            }
            if (AgenticScopeOwner.class.isAssignableFrom(declaringClass)) {
                return method.getName().equals("withAgenticScope") ? proxy : null;
            }
            if (declaringClass.isInstance(agent)) {
                return method.invoke(agent, args);
            }
            if (method.isDefault()) {
                return InvocationHandler.invokeDefault(proxy, method, args);
            }
            throw new UnsupportedOperationException("The registry agent '" + agent.name()
                    + "' does not implement " + declaringClass.getName()
                    + ": it must be invoked through an agentic system, as a sub-agent");
        };
        return createAgentProxy(interfaceClass, handler);
    }

    /** Looks up in the {@link AgentsRegistry} the agent named by the annotation of the given interface. */
    private static AgentInstance registryAgent(Class<?> interfaceClass, RegisterRegistryAgent ann) {
        String owner = "@RegisterRegistryAgent on " + interfaceClass.getSimpleName();
        String registryName = CdiLookupHelper.resolveExpression(ann.registryName());
        if (!hasText(registryName)) {
            throw new IllegalArgumentException(owner + ": 'registryName' is required.");
        }
        try {
            return AgentsRegistry.get().getAgent(registryName);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    owner + ": no agent named '" + registryName + "' in the agents registry.", e);
        }
    }

    /** Wraps a delegate agent proxy so the result implements {@link AgenticScopeOwner}. */
    private static <X> X wrapWithAgenticScope(Class<X> interfaceClass, X delegate) {
        InvocationHandler handler = (proxy, method, args) -> {
            Class<?> declaringClass = method.getDeclaringClass();
            if (AgenticScopeOwner.class.isAssignableFrom(declaringClass)) {
                return method.getName().equals("withAgenticScope") ? proxy : null;
            }
            return method.invoke(delegate, args);
        };
        return AgentUtil.buildAgent(interfaceClass, handler);
    }

    // =========================================================================
    // Shared builders
    // =========================================================================

    /**
     * Constructs a {@link NonAiAgentInstance} from resolved annotation values, handling name fall-back to the entry
     * method name (or interface simple name when there is no entry method). Shared by {@link #createForSimple} and
     * {@link #createForHumanInTheLoop}, which both wrap a delegate as a non-AI proxy.
     *
     * @param rawName the raw (possibly expression) name from the annotation
     * @param description already-resolved description (empty string when absent)
     * @param outputKey already-resolved output key (empty string when absent)
     * @param activationCondition the activation condition of the agent, or {@code null} when it has none
     */
    private static NonAiAgentInstance buildNonAiAgentInstance(
            Class<?> interfaceClass,
            Method entryMethod,
            String rawName,
            String description,
            String outputKey,
            boolean async,
            boolean optional,
            AgentListener listener,
            AgentCondition activationCondition) {
        String name = CdiLookupHelper.resolveExpression(rawName);
        if (!hasText(name)) {
            name = entryMethod != null ? entryMethod.getName() : interfaceClass.getSimpleName();
        }
        List<AgentArgument> arguments = entryMethod != null ? AgentUtil.argumentsFromMethod(entryMethod) : List.of();
        return new NonAiAgentInstance(
                interfaceClass,
                name,
                description,
                entryMethod != null ? entryMethod.getGenericReturnType() : String.class,
                outputKey,
                async,
                optional,
                arguments,
                listener,
                activationCondition);
    }

    @SuppressWarnings("unchecked")
    private static <X, S extends AgenticService<S, X>> X buildComposed(
            S builder, ComposedAgentSettings settings, Instance<Object> lookup) {
        configureCommonFields(
                builder::subAgents,
                builder::name,
                builder::description,
                builder::outputKey,
                settings.typedOutputKey() != Agent.NoTypedKey.class ? builder::outputKey : null,
                settings.name(),
                settings.description(),
                settings.outputKey(),
                settings.typedOutputKey(),
                resolveSubAgents(lookup, settings.subAgentNames()));
        InstanceAgenticScope.OwnedMemoryId ownedMemoryId = applyComposedSettings(
                settings,
                builder,
                builder::compensateOnError,
                builder::listener,
                builder::errorHandler,
                builder::output,
                builder::beforeCall,
                builder::activationCondition,
                lookup);
        return InstanceAgenticScope.attach(builder.build(), ownedMemoryId);
    }

    /**
     * Applies the options and hooks that every composed topology takes, through the matching methods of its builder:
     * the supervisor builder has them too, but is not an {@link AgenticService}.
     */
    private static InstanceAgenticScope.OwnedMemoryId applyComposedSettings(
            ComposedAgentSettings settings,
            Object builder,
            Consumer<Boolean> compensateOnErrorSetter,
            Consumer<AgentListener> listenerSetter,
            Consumer<Function<ErrorContext, ErrorRecoveryResult>> errorHandlerSetter,
            Consumer<Function<AgenticScope, Object>> outputSetter,
            Consumer<Consumer<AgenticScope>> beforeCallSetter,
            BiConsumer<String, Predicate<AgenticScope>> activationConditionSetter,
            Instance<Object> lookup) {
        if (settings.compensateOnError()) {
            compensateOnErrorSetter.accept(true);
        }
        applyListener(listenerSetter, settings.agentListenerName(), lookup);
        applyErrorHandler(errorHandlerSetter, settings.errorHandlerName(), lookup);
        applyOutputProvider(outputSetter, settings.outputProviderName(), lookup);
        applyBeforeCall(beforeCallSetter, settings.beforeCallName(), lookup);
        applyActivationCondition(
                activationConditionSetter,
                settings.activationConditionName(),
                settings.activationConditionDescription(),
                lookup);
        InstanceAgenticScope.OwnedMemoryId ownedMemoryId = applyDefaultMemoryIdSupplier(builder, settings, lookup);
        if (builder instanceof AbstractServiceBuilder<?, ?> serviceBuilder) {
            serviceBuilder.agentInstanceFactory(InstanceAgenticScope.agentFactory(ownedMemoryId));
        }
        return ownedMemoryId;
    }

    private static void configureCommonFields(
            Consumer<Collection<?>> subAgentsSetter,
            Consumer<String> nameSetter,
            Consumer<String> descriptionSetter,
            Consumer<String> outputKeySetter,
            Consumer<Class<? extends TypedKey<?>>> typedOutputKeySetter,
            String rawName,
            String rawDescription,
            String rawOutputKey,
            Class<? extends TypedKey<?>> typedOutputKey,
            List<Object> subAgents) {
        if (!subAgents.isEmpty()) {
            subAgentsSetter.accept(subAgents);
        }
        String name = CdiLookupHelper.resolveExpression(rawName);
        if (hasText(name)) {
            nameSetter.accept(name);
        }
        String description = CdiLookupHelper.resolveExpression(rawDescription);
        if (hasText(description)) {
            descriptionSetter.accept(description);
        }
        if (typedOutputKey != null && typedOutputKey != Agent.NoTypedKey.class) {
            warnIfBothOutputKeysSet(rawOutputKey, typedOutputKey);
            if (typedOutputKeySetter != null) {
                typedOutputKeySetter.accept(typedOutputKey);
            } else {
                String resolved = resolveTypedKeyName(typedOutputKey);
                if (hasText(resolved)) {
                    outputKeySetter.accept(resolved);
                }
            }
        } else {
            String outputKey = CdiLookupHelper.resolveExpression(rawOutputKey);
            if (hasText(outputKey)) {
                outputKeySetter.accept(outputKey);
            }
        }
    }

    static String resolveOutputKey(Class<? extends TypedKey<?>> typedOutputKey, String rawOutputKey) {
        if (typedOutputKey != null && typedOutputKey != Agent.NoTypedKey.class) {
            warnIfBothOutputKeysSet(rawOutputKey, typedOutputKey);
            return resolveTypedKeyName(typedOutputKey);
        }
        return CdiLookupHelper.resolveExpression(rawOutputKey);
    }

    private static void warnIfBothOutputKeysSet(String rawOutputKey, Class<? extends TypedKey<?>> typedOutputKey) {
        if (hasText(rawOutputKey)) {
            LOGGER.log(
                    Level.WARNING,
                    "Both outputKey (''{0}'') and typedOutputKey ({1}) are set; typedOutputKey takes precedence",
                    new Object[] {rawOutputKey, typedOutputKey.getName()});
        }
    }

    static String resolveTypedKeyName(Class<? extends TypedKey<?>> typedKeyClass) {
        try {
            TypedKey<?> instance = typedKeyClass.getDeclaredConstructor().newInstance();
            String name = instance.name();
            return hasText(name) ? name : typedKeyClass.getSimpleName();
        } catch (NoSuchMethodException e) {
            return typedKeyClass.getSimpleName();
        } catch (Exception e) {
            LOGGER.log(
                    Level.WARNING,
                    e,
                    () -> "Cannot instantiate TypedKey class " + typedKeyClass.getName()
                            + ", falling back to simple class name");
            return typedKeyClass.getSimpleName();
        }
    }

    private static void applyListener(
            Consumer<AgentListener> setter, String agentListenerName, Instance<Object> lookup) {
        if (!hasText(agentListenerName)) {
            return;
        }
        AgentListener listener = CdiLookupHelper.resolveSingle(lookup, AgentListener.class, agentListenerName);
        if (listener != null) {
            setter.accept(listener);
        }
    }

    // TODO: outputProvider is only supported on AgenticService and SupervisorAgentService builders.
    //  Simple, A2A, MCP, and HITL topologies lack output() on their builders (AgentBuilder, A2AAgentBuilder,
    //  McpService, HumanInTheLoop). Add outputProviderName to those annotations when the framework exposes it.

    // TODO: beforeCall is only supported on AgenticService and SupervisorAgentService builders. Simple, A2A, MCP,
    //  and HITL lack beforeCall() on their builders.
    //  Add beforeCallName to those annotations when the framework exposes it.

    private static void applyErrorHandler(
            Consumer<Function<ErrorContext, ErrorRecoveryResult>> setter,
            String errorHandlerName,
            Instance<Object> lookup) {
        applyHook(
                setter,
                errorHandlerName,
                Function.class,
                "errorHandlerName",
                "Function<ErrorContext, ErrorRecoveryResult>",
                lookup);
    }

    private static void applyOutputProvider(
            Consumer<Function<AgenticScope, Object>> setter, String outputProviderName, Instance<Object> lookup) {
        applyHook(
                setter,
                outputProviderName,
                Function.class,
                "outputProviderName",
                "Function<AgenticScope, Object>",
                lookup);
    }

    private static void applyBeforeCall(
            Consumer<Consumer<AgenticScope>> setter, String beforeCallName, Instance<Object> lookup) {
        applyHook(setter, beforeCallName, Consumer.class, "beforeCallName", "Consumer<AgenticScope>", lookup);
    }

    private static <T> void applyHook(
            Consumer<T> setter,
            String beanName,
            Class<? super T> expectedRawType,
            String hookLabel,
            String expectedSignature,
            Instance<Object> lookup) {
        T hook = CdiLookupHelper.resolveNamed(lookup, beanName, expectedRawType, hookLabel, expectedSignature);
        if (hook != null) {
            setter.accept(hook);
        }
    }

    /**
     * Sets the supplier of the memory id of the invocations whose method has no {@code @MemoryId} parameter: the one
     * the annotation names or, when it names none, the memory id of the bean instance if its CDI scope has one, see
     * {@link InstanceAgenticScope}. Only the {@link AbstractServiceBuilder} behind the builder interfaces of the
     * composed agents takes it.
     */
    private static InstanceAgenticScope.OwnedMemoryId applyDefaultMemoryIdSupplier(
            Object builder, ComposedAgentSettings settings, Instance<Object> lookup) {
        String supplierName = settings.defaultMemoryIdSupplierName();
        boolean named = hasText(CdiLookupHelper.resolveExpression(supplierName));
        Supplier<Object> supplier = null;
        if (named) {
            supplier = CdiLookupHelper.resolveNamed(
                    lookup, supplierName, Supplier.class, "defaultMemoryIdSupplierName", "Supplier<Object>");
        } else if (InstanceAgenticScope.isBoundTo(settings.scope())) {
            supplier = InstanceAgenticScope.newMemoryIdSupplier();
        }
        if (supplier == null) {
            return null;
        }
        if (builder instanceof AbstractServiceBuilder<?, ?> serviceBuilder) {
            serviceBuilder.defaultMemoryIdSupplier(supplier);
            return supplier instanceof InstanceAgenticScope.OwnedMemoryId owned ? owned : null;
        } else if (named) {
            LOGGER.log(
                    Level.WARNING,
                    "defaultMemoryIdSupplierName is ignored: the builder {0} does not take a default memory id supplier",
                    builder.getClass().getName());
        } else {
            LOGGER.log(
                    Level.WARNING,
                    "The agentic scope is not bound to the CDI scope {0} of the agent: the builder {1} does not take a"
                            + " default memory id supplier",
                    new Object[] {settings.scope().getName(), builder.getClass().getName()});
        }
        return null;
    }

    private static void applyExecutor(Consumer<Executor> setter, String executorName, Instance<Object> lookup) {
        applyHook(setter, executorName, Executor.class, "executorName", "Executor", lookup);
    }

    private static void applySummarizedContext(Consumer<String[]> setter, String[] rawSummarizedContext) {
        if (rawSummarizedContext == null || rawSummarizedContext.length == 0) {
            return;
        }
        String[] resolved = Arrays.stream(rawSummarizedContext)
                .map(CdiLookupHelper::resolveExpression)
                .filter(s -> hasText(s))
                .toArray(String[]::new);
        if (resolved.length > 0) {
            setter.accept(resolved);
        }
    }

    // =========================================================================
    // AgentComponents — resolves dependencies for @RegisterSimpleAgent
    // =========================================================================

    private record AgentComponents(
            AiServiceSettings settings,
            ChatMemory chatMemory,
            ChatMemoryProvider chatMemoryProvider,
            RetrievalAugmentor retrievalAugmentor,
            ContentRetriever contentRetriever,
            List<InputGuardrail> inputGuardrails,
            List<OutputGuardrail> outputGuardrails) {

        static AgentComponents resolve(RegisterSimpleAgent ann, Instance<Object> lookup, Class<?> interfaceClass) {
            String interfaceName = interfaceClass.getSimpleName();
            ChatMemoryProvider chatMemoryProvider =
                    CdiLookupHelper.resolveSingle(lookup, ChatMemoryProvider.class, ann.chatMemoryProviderName());
            List<Object> tools = new ArrayList<>(CdiLookupHelper.resolveToolInstances(ann.tools(), lookup));
            tools.addAll(CdiLookupHelper.resolveToolsByName(ann.toolNames(), lookup));
            AiServiceSettings settings = AiServiceSettings.builder(lookup, interfaceName)
                    .toolProviderName(ann.toolProviderName())
                    .toolProviderNames(ann.toolProviderNames())
                    .tools(tools)
                    .toolArgumentsErrorHandlerName(ann.toolArgumentsErrorHandlerName())
                    .toolExecutionErrorHandlerName(ann.toolExecutionErrorHandlerName())
                    .toolSearchStrategyName(ann.toolSearchStrategyName())
                    .hallucinatedToolNameStrategyName(ann.hallucinatedToolNameStrategyName())
                    .inputGuardrailsConfigName(ann.inputGuardrailsConfigName())
                    .outputGuardrailsConfigName(ann.outputGuardrailsConfigName())
                    .toolInputGuardrails(ann.toolInputGuardrails())
                    .toolInputGuardrailNames(ann.toolInputGuardrailNames())
                    .toolOutputGuardrails(ann.toolOutputGuardrails())
                    .toolOutputGuardrailNames(ann.toolOutputGuardrailNames())
                    .toolInputGuardrailsConfigName(ann.toolInputGuardrailsConfigName())
                    .toolOutputGuardrailsConfigName(ann.toolOutputGuardrailsConfigName())
                    .systemMessageTransformerName(ann.systemMessageTransformerName())
                    .maxToolCallingRoundTrips(ann.maxToolCallingRoundTrips())
                    .executeToolsConcurrently(ann.executeToolsConcurrently())
                    .toolExecutorName(ann.toolExecutorName())
                    .resolve();
            RetrievalAugmentor retrievalAugmentor =
                    CdiLookupHelper.resolveSingle(lookup, RetrievalAugmentor.class, ann.retrievalAugmentorName());
            return new AgentComponents(
                    settings,
                    CdiLookupHelper.resolveSingle(lookup, ChatMemory.class, ann.chatMemoryName()),
                    chatMemoryProvider == null ? null : InstanceAgenticScope.bound(chatMemoryProvider, interfaceClass),
                    retrievalAugmentor,
                    retrievalAugmentor == null
                            ? CdiLookupHelper.resolveSingle(lookup, ContentRetriever.class, ann.contentRetrieverName())
                            : null,
                    CdiLookupHelper.resolveInputGuardrails(
                            lookup, ann.inputGuardrails(), ann.inputGuardrailNames(), interfaceName),
                    CdiLookupHelper.resolveOutputGuardrails(
                            lookup, ann.outputGuardrails(), ann.outputGuardrailNames(), interfaceName));
        }

        void applyTo(AiServices<?> builder) {
            settings.applyTo(builder);
            if (chatMemory != null) {
                builder.chatMemory(chatMemory);
            }
            if (chatMemoryProvider != null) {
                builder.chatMemoryProvider(chatMemoryProvider);
            }
            if (retrievalAugmentor != null) {
                builder.retrievalAugmentor(retrievalAugmentor);
            } else if (contentRetriever != null) {
                builder.contentRetriever(contentRetriever);
            }
            if (!inputGuardrails.isEmpty()) {
                builder.inputGuardrails(inputGuardrails);
            }
            if (!outputGuardrails.isEmpty()) {
                builder.outputGuardrails(outputGuardrails);
            }
        }

        void applyTo(AgentBuilder<?, ?> builder) {
            settings.applyTo(agentBuilderTarget(builder));
            if (chatMemory != null) {
                builder.chatMemory(chatMemory);
            }
            if (chatMemoryProvider != null) {
                builder.chatMemoryProvider(chatMemoryProvider);
            }
            if (retrievalAugmentor != null) {
                builder.retrievalAugmentor(retrievalAugmentor);
            } else if (contentRetriever != null) {
                builder.contentRetriever(contentRetriever);
            }
            if (!inputGuardrails.isEmpty()) {
                builder.inputGuardrails(inputGuardrails.toArray(InputGuardrail[]::new));
            }
            if (!outputGuardrails.isEmpty()) {
                builder.outputGuardrails(outputGuardrails.toArray(OutputGuardrail[]::new));
            }
        }

        /** The methods of the agent builder of an {@code @Agent} method that {@link AiServiceSettings} sets. */
        private static AiServiceSettings.Target agentBuilderTarget(AgentBuilder<?, ?> builder) {
            return new AiServiceSettings.Target() {
                @Override
                public void toolProviders(List<ToolProvider> toolProviders) {
                    builder.toolProviders(toolProviders);
                }

                @Override
                public void tools(List<Object> tools) {
                    builder.tools(tools.toArray());
                }

                @Override
                public void toolArgumentsErrorHandler(ToolArgumentsErrorHandler handler) {
                    builder.toolArgumentsErrorHandler(handler);
                }

                @Override
                public void toolExecutionErrorHandler(ToolExecutionErrorHandler handler) {
                    builder.toolExecutionErrorHandler(handler);
                }

                @Override
                public void toolSearchStrategy(ToolSearchStrategy strategy) {
                    builder.toolSearchStrategy(strategy);
                }

                @Override
                public void hallucinatedToolNameStrategy(
                        Function<ToolExecutionRequest, ToolExecutionResultMessage> strategy) {
                    builder.hallucinatedToolNameStrategy(strategy);
                }

                @Override
                public void inputGuardrailsConfig(InputGuardrailsConfig config) {
                    builder.inputGuardrailsConfig(config);
                }

                @Override
                public void outputGuardrailsConfig(OutputGuardrailsConfig config) {
                    builder.outputGuardrailsConfig(config);
                }

                @Override
                public void toolInputGuardrails(List<ToolInputGuardrail> guardrails) {
                    builder.toolInputGuardrails(guardrails.toArray(ToolInputGuardrail[]::new));
                }

                @Override
                public void toolOutputGuardrails(List<ToolOutputGuardrail> guardrails) {
                    builder.toolOutputGuardrails(guardrails.toArray(ToolOutputGuardrail[]::new));
                }

                @Override
                public void toolInputGuardrailsConfig(ToolInputGuardrailsConfig config) {
                    builder.toolInputGuardrailsConfig(config);
                }

                @Override
                public void toolOutputGuardrailsConfig(ToolOutputGuardrailsConfig config) {
                    builder.toolOutputGuardrailsConfig(config);
                }

                @Override
                public void systemMessageTransformer(BiFunction<String, InvocationContext, String> transformer) {
                    builder.systemMessageTransformer(transformer);
                }

                @Override
                public void maxToolCallingRoundTrips(int maxToolCallingRoundTrips) {
                    builder.maxToolCallingRoundTrips(maxToolCallingRoundTrips);
                }

                @Override
                public void executeToolsConcurrently() {
                    builder.executeToolsConcurrently();
                }

                @Override
                public void executeToolsConcurrently(Executor executor) {
                    builder.executeToolsConcurrently(executor);
                }
            };
        }
    }

    // =========================================================================
    // Planner, loop exit-condition, sub-agent helpers
    // =========================================================================

    private static <X> void applyPlanner(
            PlannerBasedService<X> plannerBuilder,
            String rawPlannerName,
            Class<?> interfaceClass,
            Instance<Object> lookup) {
        String name = CdiLookupHelper.resolveExpression(rawPlannerName);
        if (!hasText(name)) {
            return;
        }
        Planner planner = CdiLookupHelper.resolveSingle(lookup, Planner.class, name);
        if (planner == null) {
            LOGGER.log(Level.WARNING, "Planner bean ''{0}'' is not resolvable, skipping", name);
            return;
        }
        plannerBuilder.planner(() -> planner);
    }

    @SuppressWarnings("unchecked")
    private static <X> void applyLoopExitCondition(
            LoopAgentService<X> loopBuilder,
            String rawExitConditionName,
            String rawExitConditionDescription,
            boolean testAfterEachIteration,
            Instance<Object> lookup) {
        String name = CdiLookupHelper.resolveExpression(rawExitConditionName);
        if (!hasText(name)) {
            return;
        }
        Object bean = resolveParameterizedBean(lookup, name, Predicate.class, BiPredicate.class);
        if (bean == null) {
            LOGGER.log(
                    Level.WARNING,
                    "Exit condition ''{0}'' is not resolvable as Predicate or BiPredicate, skipping",
                    name);
            return;
        }
        String description = CdiLookupHelper.resolveExpression(rawExitConditionDescription);
        if (bean instanceof BiPredicate) {
            BiPredicate<AgenticScope, Integer> typed = (BiPredicate<AgenticScope, Integer>) bean;
            if (hasText(description)) {
                loopBuilder.exitCondition(description, typed);
            } else {
                loopBuilder.exitCondition(typed);
            }
        } else {
            Predicate<AgenticScope> typed = (Predicate<AgenticScope>) bean;
            if (hasText(description)) {
                loopBuilder.exitCondition(description, typed);
            } else {
                loopBuilder.exitCondition(typed);
            }
        }
        if (testAfterEachIteration) {
            loopBuilder.testExitAtLoopEnd(true);
        }
    }

    /**
     * Applies the activation condition named by an agent annotation: a {@code Predicate<AgenticScope>} bean deciding
     * whether the agent runs when it is invoked as a sub-agent. Does nothing when the name is blank, and logs a warning
     * when the bean cannot be resolved.
     *
     * @param setter the {@code activationCondition(description, predicate)} method of the agent builder
     * @param rawActivationConditionName the bean name, possibly an expression
     * @param rawActivationConditionDescription the description, possibly an expression or blank
     * @param lookup CDI lookup instance for resolving the bean
     */
    public static void applyActivationCondition(
            BiConsumer<String, Predicate<AgenticScope>> setter,
            String rawActivationConditionName,
            String rawActivationConditionDescription,
            Instance<Object> lookup) {
        AgentCondition condition =
                resolveActivationCondition(rawActivationConditionName, rawActivationConditionDescription, lookup);
        if (condition != null) {
            setter.accept(condition.description(), condition.predicate());
        }
    }

    /**
     * Resolves the activation condition named by an agent annotation, for the agents built without a builder that takes
     * it.
     *
     * @return the condition, or {@code null} when the name is blank or the bean cannot be resolved
     */
    @SuppressWarnings("unchecked")
    private static AgentCondition resolveActivationCondition(
            String rawActivationConditionName, String rawActivationConditionDescription, Instance<Object> lookup) {
        String name = CdiLookupHelper.resolveExpression(rawActivationConditionName);
        if (!hasText(name)) {
            return null;
        }
        Predicate<AgenticScope> condition = CdiLookupHelper.resolveNamed(
                lookup, name, Predicate.class, "activationConditionName", "Predicate<AgenticScope>");
        if (condition == null) {
            return null;
        }
        String description = CdiLookupHelper.resolveExpression(rawActivationConditionDescription);
        return new AgentCondition(hasText(description) ? description : "<unknown>", condition);
    }

    /**
     * Resolves the helper objects of an agent: the beans named by {@code helperNames}, whose instance methods carry the
     * LangChain4j declarative helper annotations. They are shared by all the invocations of the agent.
     */
    private static List<Object> resolveHelpers(Instance<Object> lookup, String[] helperNames, Class<?> agentClass) {
        List<Object> helpers = new ArrayList<>();
        for (String rawName : helperNames) {
            String name = CdiLookupHelper.resolveExpression(rawName);
            if (!hasText(name)) {
                continue;
            }
            Instance<Object> helper = lookup.select(Object.class, NamedLiteral.of(name));
            if (helper.isResolvable()) {
                helpers.add(helper.get());
            } else {
                LOGGER.log(Level.WARNING, "Helper ''{0}'' of agent {1} is not resolvable, skipping", new Object[] {
                    name, agentClass.getName()
                });
            }
        }
        return helpers;
    }

    /** Resolves the beans named by {@code helperNames} and applies them as helper objects to a composed agent. */
    private static <B> B withHelpers(B builder, Instance<Object> lookup, String[] helperNames, Class<?> agentClass) {
        return withHelpers(builder, resolveHelpers(lookup, helperNames, agentClass));
    }

    /**
     * Applies helper objects to the builder of a composed agent. The builder comes from the {@code AgenticServices}
     * factory methods, so from the registered {@code WorkflowAgentsBuilder} for the workflow topologies; only the
     * {@link AbstractServiceBuilder} behind their interfaces takes helper objects, which a
     * {@code WorkflowAgentsBuilder} has to extend.
     */
    private static <B> B withHelpers(B builder, List<Object> helpers) {
        if (helpers.isEmpty()) {
            return builder;
        }
        if (!(builder instanceof AbstractServiceBuilder<?, ?> serviceBuilder)) {
            throw new IllegalStateException("helperNames cannot be applied: the builder "
                    + builder.getClass().getName() + " does not take helper objects");
        }
        serviceBuilder.helperObjects(helpers);
        return builder;
    }

    private static List<Object> resolveSubAgents(Instance<Object> lookup, String[] subAgentNames) {
        List<Object> subAgents = new ArrayList<>();
        for (String name : subAgentNames) {
            name = CdiLookupHelper.resolveExpression(name);
            if (!hasText(name)) {
                continue;
            }
            Instance<Object> beanInstance = lookup.select(Object.class, NamedLiteral.of(name));
            if (beanInstance.isResolvable()) {
                subAgents.add(toAgentExecutor(beanInstance.get(), name, lookup));
            } else {
                LOGGER.log(Level.WARNING, "Sub-agent ''{0}'' is not resolvable, skipping", name);
            }
        }
        return subAgents;
    }

    /** Marker interface allowing {@link #toAgentExecutor} to retrieve the underlying {@link HumanInTheLoop} spec. */
    public interface HumanInTheLoopHolder {
        /**
         * Returns the {@link HumanInTheLoop} spec associated with this agent.
         *
         * @return the human-in-the-loop specification
         */
        HumanInTheLoop getHumanInTheLoop();
    }

    // =========================================================================
    // toAgentExecutor — public utility
    // =========================================================================

    /**
     * Wraps a CDI-managed agent bean into an {@link AgentExecutor} suitable for use with agentic builders. CDI client
     * proxies (e.g., Weld proxies for {@code @ApplicationScoped} beans) lose method annotations, which prevents
     * {@link AgentUtil#agentToExecutor(Object)} from finding the agent's entry point. This method inspects the original
     * interface instead.
     *
     * <p>Use this when passing CDI-injected agent beans directly to programmatic agentic builders:
     *
     * <pre>{@code
     * AgenticServices.loopBuilder()
     *     .subAgents(CommonAgentCreator.toAgentExecutor(scorer), editor)
     *     .build();
     * }</pre>
     *
     * @param bean the CDI-managed agent bean to wrap
     * @return an {@link AgentExecutor} wrapping the given bean
     */
    public static Object toAgentExecutor(Object bean) {
        return toAgentExecutor(bean, null, null);
    }

    /**
     * Like {@link #toAgentExecutor(Object)} but also accepts the CDI bean name so that the BeanManager can be used as a
     * fallback when Weld's proxy class hierarchy does not expose the original agent interface. This fallback is
     * necessary on WildFly/Weld where the scope proxy class for an {@code @ApplicationScoped} synthetic bean may not
     * directly implement the user's annotated interface in its {@code getInterfaces()} chain.
     *
     * <p>A bean that is not a LangChain4j agent is first offered to the {@link SubAgentExecutorProvider}s: that is how
     * a class annotated with {@code jakarta.ai.agent.Agent} runs as a sub-agent.
     *
     * @param lookup the CDI lookup given to the providers; {@code null} to use {@code CDI.current()}
     */
    private static Object toAgentExecutor(Object bean, String beanName, Instance<Object> lookup) {
        if (bean instanceof AgentExecutor) {
            return bean;
        }
        Object target = bean;
        // The container proxy of a registry agent does not always expose the framework interfaces (ArC)
        for (Class<?> iface : allInterfaces(bean.getClass())) {
            if (iface.isAnnotationPresent(RegisterRegistryAgent.class)) {
                return registryAgentExecutor(iface);
            }
            // Behind the proxy of ArC a composed agent is not seen as an agent
            if (isComposedAgent(iface)) {
                AgentExecutor executor = composedAgentExecutor(bean, iface);
                if (executor != null) {
                    return executor;
                }
                target = contextualInstance(bean);
                break;
            }
        }
        if (target instanceof InternalAgent ia) {
            List<Class<?>> hierarchy = allInterfaces(bean.getClass());
            LOGGER.log(
                    Level.FINE,
                    "toAgentExecutor: bean class={0}, beanName={1}, interfaces in hierarchy={2}",
                    new Object[] {
                        bean.getClass().getName(),
                        beanName,
                        hierarchy.stream().map(Class::getName).collect(Collectors.joining(", "))
                    });
            // Primary path: traverse the full class hierarchy (covers @Dependent beans and most CDI impls)
            for (Class<?> iface : hierarchy) {
                AgentExecutor executor = tryBuildExecutor(bean, ia, iface);
                if (executor != null) {
                    LOGGER.log(Level.FINE, "toAgentExecutor: resolved via class hierarchy using {0}", iface.getName());
                    return executor;
                }
            }
            // Fallback: use BeanManager to find the original interface from the bean's declared types.
            // Needed on WildFly/Weld where the scope proxy class hides the user interface.
            if (beanName != null) {
                Class<?> agentIface = findAgentInterfaceViaBeanManager(beanName);
                LOGGER.log(
                        Level.FINE,
                        "toAgentExecutor: class hierarchy failed, BeanManager lookup for ''{0}'' returned {1}",
                        new Object[] {beanName, agentIface != null ? agentIface.getName() : "null"});
                if (agentIface != null) {
                    AgentExecutor executor = tryBuildExecutor(bean, ia, agentIface);
                    if (executor != null) return executor;
                }
            }
            // Last resort: unwrap the CDI scope proxy to let AgentUtil inspect the actual instance.
            // Weld's scope proxies implement TargetInstanceProxy.getTargetInstance() which returns the
            // real bean. For marker-interface agents (no abstract method), the agentic framework stores
            // the executor on the actual instance and AgentUtil needs to see it directly.
            InternalAgent unwrapped = unwrapCdiProxy(ia);
            LOGGER.log(
                    Level.FINE,
                    "toAgentExecutor: all strategies failed for bean class={0},"
                            + " delegating to AgentUtil on unwrapped target={1}",
                    new Object[] {
                        bean.getClass().getName(), unwrapped.getClass().getName()
                    });
            return AgentUtil.agentToExecutor(unwrapped);
        }
        List<SubAgentExecutorProvider> providers = SubAgentProviders.forCurrentClassLoader();
        if (!providers.isEmpty()) {
            SubAgentExecutorProvider.Candidate candidate =
                    new SubAgentExecutorProvider.Candidate(bean, beanName, lookup != null ? lookup : currentLookup());
            for (SubAgentExecutorProvider provider : providers) {
                Optional<Object> subAgent;
                try {
                    subAgent = provider.subAgentFor(candidate);
                } catch (LinkageError e) {
                    // What the provider is for is not on the class path: the bean is not one of its agents
                    LOGGER.log(
                            Level.WARNING,
                            e,
                            () -> "Sub-agent provider " + provider.getClass().getName()
                                    + " is ignored, a class it needs is missing");
                    continue;
                }
                if (subAgent.isPresent()) {
                    LOGGER.log(Level.FINE, "toAgentExecutor: bean class={0} handled by {1}", new Object[] {
                        bean.getClass().getName(), provider.getClass().getName()
                    });
                    return AgentUtil.agentToExecutor(subAgent.get());
                }
            }
        }
        return AgentUtil.agentToExecutor(bean);
    }

    /**
     * The client proxies of Quarkus ArC only have the methods of the agent interface, whatever the types of the bean:
     * the framework interfaces are those of the instance behind them. Getting it creates the bean when its context has
     * no instance yet: what the creation throws, or an inactive context, is reported as it is.
     */
    static Object contextualInstance(Object agent) {
        if (agent instanceof ComposedSubAgent subAgent) {
            return contextualInstance(subAgent.bean());
        }
        if (agent instanceof AgentInstance) {
            return agent;
        }
        Method contextualInstance;
        try {
            contextualInstance = agent.getClass().getMethod("arc_contextualInstance");
        } catch (NoSuchMethodException e) {
            // not a proxy of ArC
            return agent;
        }
        try {
            return contextualInstance.invoke(agent);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException failure) {
                throw failure;
            }
            if (e.getCause() instanceof Error failure) {
                throw failure;
            }
            throw new IllegalStateException(
                    "Cannot get the instance behind " + agent.getClass().getName(), e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(
                    "Cannot get the instance behind " + agent.getClass().getName(), e);
        }
    }

    private static boolean isComposedAgent(Class<?> iface) {
        return COMPOSED_AGENT_DEFAULT_NAMES.keySet().stream().anyMatch(iface::isAnnotationPresent);
    }

    /**
     * A composed agent run as a sub-agent. The bean is resolved at each execution, so that an agent with a narrower
     * scope than its caller is the one of the current context, and never one whose context has ended.
     *
     * <p>The planner of an agent keeps its position in the shared agentic scope under the id of the agent, which is its
     * name, the same for all the unnamed agents of a topology. LangChain4j makes the ids of nested agents unique once,
     * on the instances it is given; here each run gets an id made of the position in the caller and of the agent
     * interface, which is stable: a suspended agent finds its position again.
     *
     * @param bean the agent bean, a client proxy when it has a normal scope
     * @param type the agent interface
     * @param invoker the invoker of the agent, whose id holds its position in the caller
     */
    private record ComposedSubAgent(Object bean, Class<?> type, AgentInvoker invoker) implements AgenticScopeOwner {

        @Override
        public AgenticScopeOwner withAgenticScope(DefaultAgenticScope agenticScope) {
            AgenticScopeOwner scoped = current().withAgenticScope(agenticScope);
            // a new object for this run: the id of the shared agent does not change
            if (scoped instanceof InternalAgent agent) {
                String position = invoker.agentId().substring(invoker.name().length());
                agent.appendId(position + "@" + type.getName());
            }
            return scoped;
        }

        @Override
        public AgenticScopeRegistry registry() {
            return current().registry();
        }

        private AgenticScopeOwner current() {
            return (AgenticScopeOwner) contextualInstance(bean);
        }
    }

    /**
     * The executor of a composed agent, described by its interface only: the caller can then be created while the
     * context of the sub-agent is not active, a request-scoped one outside of a request for instance. In an active
     * context the agent is resolved nevertheless, so that one that cannot be created fails the creation of its caller.
     *
     * @return the executor, {@code null} when the agent has no entry method or cannot share the scope of its caller
     */
    private static AgentExecutor composedAgentExecutor(Object bean, Class<?> iface) {
        Method entryMethod = findEntryMethod(iface);
        if (entryMethod == null) {
            return null;
        }
        AgentCondition condition;
        try {
            if (!(contextualInstance(bean) instanceof InternalAgent agent) || !(agent instanceof AgenticScopeOwner)) {
                return null;
            }
            AgentCondition declared = agent.activationCondition();
            condition = declared == null ? null : currentActivationCondition(bean, declared.description());
        } catch (ContextNotActiveException e) {
            LOGGER.log(
                    Level.FINE,
                    e,
                    () -> "The context of sub-agent " + iface.getName()
                            + " is not active: it is resolved when it is executed");
            // whether the agent has a condition is not known yet
            condition = currentActivationCondition(bean, "<unknown>");
        }
        AgentAnnotationMeta meta = AgentAnnotationMeta.detect(iface);
        String name = meta.name();
        String description = meta.description();
        String outputKey = resolveOutputKey(meta.rawTypedOutputKey(), meta.rawOutputKey());
        Agent declared = entryMethod.getAnnotation(Agent.class);
        if (declared != null) {
            name = firstText(name, declared.name(), entryMethod.getName());
            description = firstText(description, declared.description(), declared.value());
            outputKey = firstText(outputKey, AgentUtil.outputKey(declared.outputKey(), declared.typedOutputKey()), "");
        }
        AgentInvoker invoker = AgentUtil.nonAiAgentInvoker(
                entryMethod,
                firstText(name, COMPOSED_AGENT_DEFAULT_NAMES.get(meta.annotationClass()), entryMethod.getName()),
                firstText(description, null, ""),
                firstText(outputKey, null, ""),
                meta.async(),
                meta.optional(),
                condition);
        return new AgentExecutor(invoker, new ComposedSubAgent(bean, iface, invoker));
    }

    /** The activation condition, if any, of the composed agent of the current context, see {@link ComposedSubAgent}. */
    private static AgentCondition currentActivationCondition(Object bean, String description) {
        return new AgentCondition(description, agenticScope -> {
            AgentCondition condition = ((InternalAgent) contextualInstance(bean)).activationCondition();
            return condition == null || condition.test(agenticScope);
        });
    }

    /** @return the lookup of the running CDI container, {@code null} when there is none */
    private static Instance<Object> currentLookup() {
        try {
            return CDI.current();
        } catch (IllegalStateException e) {
            return null;
        }
    }

    /**
     * The {@link SubAgentExecutorProvider}s that the caller can see. They are loaded each time, which happens once for
     * each bean that is not a LangChain4j agent, when a topology is created: on a server where this module is shared,
     * each application then gets providers that see its own classes, and none is kept after the application is gone.
     */
    private static final class SubAgentProviders {

        private SubAgentProviders() {}

        /** @return the providers that the context class loader of the thread and the one of this class can see */
        static List<SubAgentExecutorProvider> forCurrentClassLoader() {
            return load(
                    Thread.currentThread().getContextClassLoader(), SubAgentExecutorProvider.class.getClassLoader());
        }

        private static List<SubAgentExecutorProvider> load(ClassLoader first, ClassLoader second) {
            Map<Class<?>, SubAgentExecutorProvider> providers = new LinkedHashMap<>();
            addAll(providers, first);
            if (second != first) {
                addAll(providers, second);
            }
            return List.copyOf(providers.values());
        }

        /** A provider that cannot be loaded is left out, with a warning: the others, and plain beans, still work. */
        private static void addAll(Map<Class<?>, SubAgentExecutorProvider> providers, ClassLoader classLoader) {
            Iterator<SubAgentExecutorProvider> iterator;
            try {
                iterator = ServiceLoader.load(SubAgentExecutorProvider.class, classLoader)
                        .iterator();
            } catch (ServiceConfigurationError | LinkageError e) {
                LOGGER.log(Level.WARNING, "The sub-agent providers cannot be listed", e);
                return;
            }
            while (true) {
                try {
                    if (!iterator.hasNext()) {
                        return;
                    }
                    SubAgentExecutorProvider provider = iterator.next();
                    providers.putIfAbsent(provider.getClass(), provider);
                } catch (ServiceConfigurationError | LinkageError e) {
                    LOGGER.log(Level.WARNING, "A sub-agent provider cannot be loaded and is ignored", e);
                }
            }
        }
    }

    /** The agent of the registry is already built: it is executed as it is, not through the bean. */
    private static AgentExecutor registryAgentExecutor(Class<?> iface) {
        return AgentUtil.agentToExecutor(registryAgent(iface, iface.getAnnotation(RegisterRegistryAgent.class)));
    }

    /**
     * Attempts to unwrap a CDI scope proxy to its underlying target instance. Weld's scope proxies implement
     * {@code TargetInstanceProxy.getTargetInstance()}; other containers may expose a similar mechanism. Returns
     * {@code ia} unchanged when no unwrapping is possible.
     */
    private static InternalAgent unwrapCdiProxy(InternalAgent ia) {
        try {
            Method getTargetInstance = ia.getClass().getMethod("getTargetInstance");
            Object target = getTargetInstance.invoke(ia);
            if (target instanceof InternalAgent unwrapped && target != ia) {
                return unwrapped;
            }
        } catch (Exception e) {
            LOGGER.log(
                    Level.FINE,
                    "unwrapCdiProxy: could not unwrap CDI proxy of type "
                            + ia.getClass().getName(),
                    e);
        }
        return ia;
    }

    private static AgentExecutor tryBuildExecutor(Object bean, InternalAgent ia, Class<?> iface) {
        AgentAnnotationMeta meta = AgentAnnotationMeta.detect(iface);
        if (meta == null) return null;
        if (iface.isAnnotationPresent(RegisterRegistryAgent.class)) {
            return registryAgentExecutor(iface);
        }
        if (isComposedAgent(iface)) {
            AgentExecutor executor = composedAgentExecutor(bean, iface);
            if (executor != null) {
                return executor;
            }
        }
        Method entryMethod = findEntryMethod(iface);
        // HITL agents may be marker interfaces with no abstract method (only static methods).
        // Even when an entry method exists, execution must go through HumanInTheLoop.askUser
        // on the spec rather than through the user's interface method on the CDI proxy.
        if (bean instanceof HumanInTheLoopHolder holder) {
            HumanInTheLoop spec = holder.getHumanInTheLoop();
            String resolvedName = meta.name();
            String name = hasText(resolvedName)
                    ? resolvedName
                    : (entryMethod != null ? entryMethod.getName() : iface.getSimpleName());
            Method askUser = findAskUserMethod();
            AgentInvoker invoker = AgentInvoker.fromSpec(spec, askUser, name);
            return new AgentExecutor(invoker, spec);
        }
        if (entryMethod == null) {
            LOGGER.log(
                    Level.WARNING,
                    "tryBuildExecutor: {0} is an agent interface but findEntryMethod returned null"
                            + " (no abstract method declared directly on the interface)",
                    iface.getName());
            return null;
        }
        // The stereotype only holds what it sets: the built agent also knows what @Agent on its method declares
        String name = firstText(meta.name(), ia.name(), entryMethod.getName());
        String desc = firstText(meta.description(), ia.description(), "");
        String outputKey =
                firstText(resolveOutputKey(meta.rawTypedOutputKey(), meta.rawOutputKey()), ia.outputKey(), "");
        boolean async = meta.async() || ia.async();
        boolean optional = meta.optional() || ia.optional();
        // The executor decides from the invoker whether the agent runs, so the activation condition of the agent
        // must be carried over to it
        AgentInvoker invoker = AgentUtil.nonAiAgentInvoker(
                entryMethod, name, desc, outputKey, async, optional, ia.activationCondition());
        return new AgentExecutor(invoker, ia);
    }

    private static String firstText(String first, String second, String fallback) {
        if (hasText(first)) {
            return first;
        }
        return hasText(second) ? second : fallback;
    }

    private static Class<?> findAgentInterfaceViaBeanManager(String beanName) {
        try {
            BeanManager bm = CDI.current().getBeanManager();
            Set<Bean<?>> beans = bm.getBeans(beanName);
            LOGGER.log(
                    Level.FINE,
                    "findAgentInterfaceViaBeanManager: BeanManager.getBeans(''{0}'') returned {1} bean(s)",
                    new Object[] {beanName, beans.size()});
            for (Bean<?> b : beans) {
                LOGGER.log(Level.FINE, "findAgentInterfaceViaBeanManager: bean={0}, types={1}", new Object[] {
                    b.getBeanClass().getName(),
                    b.getTypes().stream().map(Object::toString).collect(Collectors.joining(", "))
                });
                for (Type t : b.getTypes()) {
                    if (t instanceof Class<?> cls && AgentAnnotationMeta.isAgentInterface(cls)) {
                        return cls;
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.log(
                    Level.WARNING,
                    "findAgentInterfaceViaBeanManager: BeanManager lookup failed for ''" + beanName + "''",
                    e);
        }
        return null;
    }

    private static boolean hasPlannerSupplierMethod(Class<?> interfaceClass, List<Object> helpers) {
        for (Method method : interfaceClass.getDeclaredMethods()) {
            if (method.isAnnotationPresent(PlannerSupplier.class)) {
                return true;
            }
        }
        return !helpers.isEmpty()
                && AgentHelpers.of(interfaceClass, helpers)
                        .select(PlannerSupplier.class)
                        .isPresent();
    }

    // =========================================================================
    // CDI resolution helpers
    // =========================================================================

    /**
     * Tries to resolve a CDI bean by name whose declared type is parameterized (e.g. {@code Predicate<AgenticScope>}).
     * Some containers (notably Weld on WildFly) do not match a raw type qualifier when the bean's actual generic type
     * differs. The resolution strategy is:
     *
     * <ol>
     *   <li>For each {@code candidateType}, attempt {@link CdiLookupHelper#resolveSingle} by raw type and name.
     *   <li>If all raw lookups fail, resolve by name as {@code Object} and return the first candidate that is an
     *       {@code instanceof} one of the types.
     * </ol>
     *
     * @return the resolved bean, or {@code null} when no resolvable bean matches any candidate type.
     */
    @SuppressWarnings("unchecked")
    private static Object resolveParameterizedBean(Instance<Object> lookup, String name, Class<?>... candidateTypes) {
        for (Class<?> type : candidateTypes) {
            Object bean = CdiLookupHelper.resolveSingle(lookup, (Class<Object>) type, name);
            if (bean != null) return bean;
        }
        Instance<Object> namedInst = lookup.select(Object.class, NamedLiteral.of(name));
        if (namedInst.isResolvable()) {
            Object candidate = namedInst.get();
            for (Class<?> type : candidateTypes) {
                if (type.isInstance(candidate)) return candidate;
            }
        }
        return null;
    }

    // =========================================================================
    // A2A SPI loader
    // =========================================================================

    private static final class A2ABuilderHolder {
        static final dev.langchain4j.cdi.agent.spi.A2AAgentBuilder INSTANCE = ServiceLoader.load(
                        dev.langchain4j.cdi.agent.spi.A2AAgentBuilder.class)
                .findFirst()
                .orElse(null);
    }

    private static dev.langchain4j.cdi.agent.spi.A2AAgentBuilder loadA2ABuilder() {
        if (A2ABuilderHolder.INSTANCE == null) {
            throw new IllegalStateException(
                    "A2A topology requires the langchain4j-cdi-a2a dependency on the classpath. "
                            + "Add dev.langchain4j.cdi:langchain4j-cdi-a2a to your project.");
        }
        return A2ABuilderHolder.INSTANCE;
    }

    // =========================================================================
    // Entry-method discovery
    // =========================================================================

    /**
     * Collects all interfaces implemented by {@code clazz} and its superclasses. Necessary because CDI client proxies
     * (e.g., Weld proxies in WildFly) may extend an intermediate subclass that implements the user interface, so
     * {@code clazz.getInterfaces()} alone does not always include the original annotated interface.
     */
    private static List<Class<?>> allInterfaces(Class<?> clazz) {
        Set<Class<?>> seen = new LinkedHashSet<>();
        collectInterfaces(clazz, seen);
        return new ArrayList<>(seen);
    }

    private static void collectInterfaces(Class<?> clazz, Set<Class<?>> seen) {
        if (clazz == null || clazz == Object.class) return;
        for (Class<?> iface : clazz.getInterfaces()) {
            if (seen.add(iface)) {
                collectInterfaces(iface, seen);
            }
        }
        collectInterfaces(clazz.getSuperclass(), seen);
    }

    private static Method findAskUserMethodOnInterface(Class<?> interfaceClass, String askUserMethodName) {
        Predicate<Method> signature = m -> Modifier.isStatic(m.getModifiers())
                && m.getParameterCount() == 1
                && AgenticScope.class.isAssignableFrom(m.getParameterTypes()[0])
                && String.class.equals(m.getReturnType());
        if (hasText(askUserMethodName)) {
            return Arrays.stream(interfaceClass.getDeclaredMethods())
                    .filter(signature)
                    .filter(m -> m.getName().equals(askUserMethodName))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException(
                            "@RegisterHumanInTheLoopAgent interface " + interfaceClass.getName()
                                    + " declares askUser=\"" + askUserMethodName
                                    + "\" but no static String " + askUserMethodName
                                    + "(AgenticScope) method was found"));
        }
        List<Method> candidates = Arrays.stream(interfaceClass.getDeclaredMethods())
                .filter(signature)
                .toList();
        if (candidates.size() > 1) {
            throw new IllegalArgumentException("@RegisterHumanInTheLoopAgent interface " + interfaceClass.getName()
                    + " declares multiple static String(AgenticScope) methods ("
                    + candidates.stream().map(Method::getName).collect(Collectors.joining(", "))
                    + "); set the askUser attribute to select one");
        }
        if (candidates.isEmpty()) {
            throw new IllegalArgumentException("@RegisterHumanInTheLoopAgent interface " + interfaceClass.getName()
                    + " must declare a static String(AgenticScope) method to provide the human response");
        }
        return candidates.get(0);
    }

    private static Method findAskUserMethod() {
        return AgentUtil.getAnnotatedMethodOnClass(HumanInTheLoop.class, Agent.class)
                .orElseGet(() -> {
                    try {
                        return HumanInTheLoop.class.getMethod("askUser", AgenticScope.class);
                    } catch (NoSuchMethodException e) {
                        throw new IllegalStateException("HumanInTheLoop.askUser(AgenticScope) not found", e);
                    }
                });
    }

    private static Method findEntryMethod(Class<?> agentInterface) {
        // Check methods declared directly on the interface first.
        List<Method> declared = Arrays.stream(agentInterface.getDeclaredMethods())
                .filter(m -> !m.isDefault() && !Modifier.isStatic(m.getModifiers()))
                .toList();
        if (declared.size() > 1) {
            throw new IllegalArgumentException("Agent interface "
                    + agentInterface.getName()
                    + " must declare exactly one abstract method, but found: "
                    + declared.stream().map(Method::getName).collect(Collectors.joining(", ")));
        }
        if (!declared.isEmpty()) {
            return declared.get(0);
        }
        // Fall back to searching all public abstract methods including those inherited from parent
        // interfaces. This handles the pattern where the entry method is declared in a shared base
        // interface extended by the agent interface.
        List<Method> inherited = Arrays.stream(agentInterface.getMethods())
                .filter(m -> !m.isDefault() && !m.isSynthetic() && !Modifier.isStatic(m.getModifiers()))
                .distinct()
                .toList();
        if (inherited.size() > 1) {
            LOGGER.log(
                    Level.WARNING,
                    "Agent interface {0} inherits multiple abstract methods ({1}); cannot determine"
                            + " entry point — declare exactly one abstract method on the interface itself",
                    new Object[] {
                        agentInterface.getName(),
                        inherited.stream().map(Method::getName).collect(Collectors.joining(", "))
                    });
            return null;
        }
        return inherited.isEmpty() ? null : inherited.get(0);
    }
}
