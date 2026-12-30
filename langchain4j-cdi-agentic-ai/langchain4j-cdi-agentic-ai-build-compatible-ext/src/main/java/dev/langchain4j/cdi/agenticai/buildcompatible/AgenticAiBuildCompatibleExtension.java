package dev.langchain4j.cdi.agenticai.buildcompatible;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.LlmSettings;
import dev.langchain4j.cdi.agenticai.llm.LangChain4jLargeLanguageModel;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadataReader;
import dev.langchain4j.cdi.agenticai.metadata.ContainerView;
import dev.langchain4j.cdi.agenticai.metadata.TriggerMethod;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowContext;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowEngine;
import dev.langchain4j.model.chat.ChatModel;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.NormalScope;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.event.Startup;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.Specializes;
import jakarta.enterprise.inject.Stereotype;
import jakarta.enterprise.inject.build.compatible.spi.BeanInfo;
import jakarta.enterprise.inject.build.compatible.spi.BuildCompatibleExtension;
import jakarta.enterprise.inject.build.compatible.spi.ClassConfig;
import jakarta.enterprise.inject.build.compatible.spi.Discovery;
import jakarta.enterprise.inject.build.compatible.spi.Enhancement;
import jakarta.enterprise.inject.build.compatible.spi.Messages;
import jakarta.enterprise.inject.build.compatible.spi.MetaAnnotations;
import jakarta.enterprise.inject.build.compatible.spi.MethodConfig;
import jakarta.enterprise.inject.build.compatible.spi.ParameterConfig;
import jakarta.enterprise.inject.build.compatible.spi.Registration;
import jakarta.enterprise.inject.build.compatible.spi.Synthesis;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticComponents;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticObserverBuilder;
import jakarta.enterprise.inject.build.compatible.spi.Types;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.lang.model.AnnotationInfo;
import jakarta.enterprise.lang.model.declarations.ClassInfo;
import jakarta.inject.Named;
import jakarta.inject.Scope;
import jakarta.inject.Singleton;
import java.lang.annotation.Annotation;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.WildcardType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

/**
 * Build-compatible CDI extension for Jakarta Agentic AI, for the frameworks that wire the beans at build time (Quarkus,
 * Helidon). It does what the portable extension does, with the build-compatible phases.
 *
 * <p>For each class annotated with {@code jakarta.ai.agent.Agent} it:
 *
 * <ul>
 *   <li>makes the agent {@code @WorkflowScoped} when it declares no scope, and gives it its agent name as bean name
 *       when it has none;
 *   <li>takes the place of the container as the observer of the triggering event: the parameters of the
 *       {@code @Trigger} methods lose their {@code @Observes} annotation, and a synthetic observer starts the workflow
 *       instead;
 *   <li>reports what makes the agent invalid as errors of the deployment.
 * </ul>
 *
 * It also registers the context of {@code @WorkflowScoped}, an {@link AgentRunner} bean, and a
 * {@code LargeLanguageModel} bean when the application has none without qualifier.
 *
 * <p>The workflow engine is created when the application starts, by {@link AgentRunnerCreator}, and reads the agents
 * again from their classes: an agent that was valid when the application was built and is not when it runs stops the
 * start.
 *
 * <p>Unlike the portable extension it cannot ask the container which beans exist: a phase parameter that no bean
 * satisfies is found when the phase runs, not when the application is deployed. On Quarkus, a bean that is only looked
 * up is removed when the application is built: this extension names the bean classes it can see are looked up (see
 * {@link #keepLookedUpBeans}), the others are to be {@code @Unremovable} or named.
 *
 * <p>A {@code @Trigger} method is never an observer method of the container, also in a class that is not an agent. Two
 * beans with one name are left to the container to report.
 *
 * <p>Use this extension or the portable one, not both: in a container that runs both kinds (Weld), the portable
 * extension fails the deployment when it finds the beans of this one.
 */
public class AgenticAiBuildCompatibleExtension implements BuildCompatibleExtension {

    /** The name of the {@link AgentRunner} bean: a bean that is only looked up needs one to be kept by Quarkus. */
    public static final String AGENT_RUNNER_BEAN_NAME = WorkflowEngine.AGENT_RUNNER_BEAN_NAME;

    /** The name of the {@code LargeLanguageModel} bean this extension registers, for the same reason. */
    public static final String LARGE_LANGUAGE_MODEL_BEAN_NAME = LangChain4jLargeLanguageModel.BEAN_NAME;

    private static final Logger LOGGER = Logger.getLogger(AgenticAiBuildCompatibleExtension.class.getName());

    // Static, as in the other build-compatible extensions of this project: a container may create one instance of the
    // extension for each phase
    private static final Set<String> agentClassNames = new HashSet<>();
    /** The enabled beans of the agents: the name of the bean class, and the name of its scope. */
    private static final Map<String, String> agentScopes = new LinkedHashMap<>();

    /** The beans another bean specializes: they are not enabled, though the container shows them. */
    private static final Set<String> specializedClassNames = new HashSet<>();
    /** The tools and guardrails that {@code @LlmSettings} names by class: looked up, never injected. */
    private static final Set<String> lookedUpClassNames = new HashSet<>();

    private static boolean applicationProvidesModel;

    private static final Set<String> SESSION_BEAN_ANNOTATIONS =
            Set.of("jakarta.ejb.Stateless", "jakarta.ejb.Stateful", "jakarta.ejb.Singleton");

    /** Creates a new instance. */
    public AgenticAiBuildCompatibleExtension() {}

    /**
     * Registers the context of {@code @WorkflowScoped}.
     *
     * @param metaAnnotations where contexts are registered
     */
    @Discovery
    public void registerContext(MetaAnnotations metaAnnotations) {
        // A new build of the application, as in the development mode of Quarkus
        agentClassNames.clear();
        agentScopes.clear();
        specializedClassNames.clear();
        lookedUpClassNames.clear();
        applicationProvidesModel = false;
        metaAnnotations.addContext(WorkflowScoped.class, WorkflowContext.class);
    }

    /**
     * Prepares the classes of the agents: scope, bean name, and no container observer for their trigger.
     *
     * <p>Also called for the classes that only have a {@code @Trigger} method, the superclasses of agents: a
     * {@code @Trigger} method is never an observer method of the container.
     *
     * @param classConfig a class that uses {@code @Agent} or {@code @Trigger}
     * @param messages where errors are reported
     */
    @Enhancement(
            types = Object.class,
            withSubtypes = true,
            withAnnotations = {Agent.class, Trigger.class})
    @Priority(10)
    public void prepareAgent(ClassConfig classConfig, Messages messages) {
        ClassInfo info = classConfig.info();
        for (MethodConfig method : classConfig.methods()) {
            if (method.info().hasAnnotation(Trigger.class)) {
                for (ParameterConfig parameter : method.parameters()) {
                    parameter.removeAnnotation(AgenticAiBuildCompatibleExtension::isObserves);
                }
            }
        }
        if (!info.hasAnnotation(Agent.class) || info.isInterface() || info.isAbstract()) {
            return;
        }
        Class<?> agentClass = load(info.name());
        if (agentClass == null
                || !agentClass.isAnnotationPresent(Agent.class)
                || Modifier.isAbstract(agentClass.getModifiers())) {
            // @Agent is not inherited: a subclass of an agent is not one
            return;
        }
        if (info.annotations().stream().anyMatch(annotation -> SESSION_BEAN_ANNOTATIONS.contains(annotation.name()))) {
            // The phases are invoked reflectively on the instance of the bean, which a session bean does not give
            messages.error("Jakarta Agentic AI: agent " + info.name()
                    + " is a session bean, which this implementation does not support. Make it a managed bean, and"
                    + " inject the session beans it needs");
            return;
        }
        agentClassNames.add(info.name());
        collectPhaseParameterTypes(agentClass);
        LlmSettings settings = agentClass.getAnnotation(LlmSettings.class);
        if (settings != null) {
            Stream.of(
                            settings.tools(),
                            settings.inputGuardrails(),
                            settings.outputGuardrails(),
                            settings.toolInputGuardrails(),
                            settings.toolOutputGuardrails())
                    .flatMap(Arrays::stream)
                    .map(Class::getName)
                    .forEach(lookedUpClassNames::add);
        }
        // As the container sees the class: another extension may have given it a scope. The scope that the stereotype
        // @Agent gives does not count: Quarkus does not know the stereotype when the API is not in its index, and an
        // agent without a scope of its own is then not a bean
        if (!declares(
                info.annotations(),
                new HashSet<>(Set.of(Agent.class.getName())),
                AgenticAiBuildCompatibleExtension::isScope)) {
            classConfig.addAnnotation(WorkflowScoped.class);
        }
        // A bean that specializes another one has the name of that bean, and may not declare one
        if (!info.hasAnnotation(Named.class) && !info.hasAnnotation(Specializes.class)) {
            classConfig.addAnnotation(NamedLiteral.of(AgentMetadataReader.agentName(agentClass)));
        }
    }

    /** The classes the phases of an agent take as parameters: those that are beans are looked up, never injected. */
    private static void collectPhaseParameterTypes(Class<?> agentClass) {
        try {
            for (Class<?> type = agentClass; type != null && type != Object.class; type = type.getSuperclass()) {
                for (Method method : type.getDeclaredMethods()) {
                    if (!AgentMetadataReader.isWorkflowMethod(method)) {
                        continue;
                    }
                    for (Class<?> parameter : method.getParameterTypes()) {
                        String name = parameter.getName();
                        if (!parameter.isPrimitive()
                                && !parameter.isArray()
                                && !name.startsWith("java.")
                                && !name.startsWith("jakarta.")) {
                            lookedUpClassNames.add(name);
                        }
                    }
                }
            }
        } catch (LinkageError e) {
            // Reported when the agent is read
            LOGGER.log(Level.FINE, "The methods of " + agentClass.getName() + " cannot be read", e);
        }
    }

    /**
     * Gives a bean name to the bean classes that are only looked up, as the extension of the AI services does for
     * tools: Quarkus removes the beans that nothing injects, unless they have a name. They are the tools and the
     * guardrails that {@code @LlmSettings} names by class, and the bean classes that phases take as parameters. A bean
     * a phase takes through an interface is not found this way.
     *
     * @param classConfig a class of the application
     */
    @Enhancement(types = Object.class, withSubtypes = true)
    @Priority(20)
    public void keepLookedUpBeans(ClassConfig classConfig) {
        if (lookedUpClassNames.contains(classConfig.info().name())) {
            nameIfUnnamed(classConfig);
        }
    }

    /**
     * Gives a bean name to the models of the application, for the same reason: its own {@code LargeLanguageModel},
     * which takes the place of ours, and its {@code ChatModel} bean classes are only looked up.
     *
     * @param classConfig a class that is a {@code LargeLanguageModel} or a {@code ChatModel}
     */
    @Enhancement(
            types = {LargeLanguageModel.class, ChatModel.class},
            withSubtypes = true)
    @Priority(20)
    public void keepModels(ClassConfig classConfig) {
        // Not the class of our own model, which is not a bean class
        if (!classConfig.info().name().startsWith(LangChain4jLargeLanguageModel.class.getName())) {
            nameIfUnnamed(classConfig);
        }
    }

    private static void nameIfUnnamed(ClassConfig classConfig) {
        ClassInfo info = classConfig.info();
        // A name that a stereotype gives is a name too
        if (!info.isInterface()
                && !info.isAbstract()
                && !declares(info.annotations(), new HashSet<>(), AgenticAiBuildCompatibleExtension::isNamed)) {
            classConfig.addAnnotation(NamedLiteral.of("quarkus-protected-" + info.name()));
        }
    }

    private static boolean isNamed(AnnotationInfo annotation) {
        return annotation.name().equals(Named.class.getName());
    }

    private static boolean isScope(AnnotationInfo annotation) {
        ClassInfo type = annotation.declaration();
        return type.hasAnnotation(Scope.class) || type.hasAnnotation(NormalScope.class);
    }

    private static boolean isObserves(AnnotationInfo annotation) {
        return annotation.name().equals(Observes.class.getName())
                || annotation.name().equals(ObservesAsync.class.getName());
    }

    /** @return whether one of the annotations is what is looked for, directly or through a stereotype */
    private static boolean declares(
            Collection<AnnotationInfo> annotations, Set<String> visited, Predicate<AnnotationInfo> lookedFor) {
        for (AnnotationInfo annotation : annotations) {
            if (lookedFor.test(annotation)) {
                return true;
            }
            ClassInfo type = annotation.declaration();
            if (type.hasAnnotation(Stereotype.class)
                    && visited.add(type.name())
                    && declares(type.annotations(), visited, lookedFor)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps the agents that are enabled beans, with the scope the container resolved for them.
     *
     * @param bean a bean of the application
     */
    @Registration(types = Object.class)
    public void agentBean(BeanInfo bean) {
        if (!bean.isClassBean()) {
            return;
        }
        ClassInfo beanClass = bean.declaringClass();
        if (beanClass.hasAnnotation(Specializes.class) && beanClass.superClassDeclaration() != null) {
            specializedClassNames.add(beanClass.superClassDeclaration().name());
        }
        if (agentClassNames.contains(beanClass.name())) {
            agentScopes.put(
                    bean.declaringClass().name(), bean.scope().annotation().name());
        }
    }

    /**
     * Notes whether the application brings its own {@code LargeLanguageModel} for the injection points without
     * qualifier: ours then stays out of the way.
     *
     * <p>Only the beans the container discovers are seen here: a {@code LargeLanguageModel} that another
     * build-compatible extension registers is not, and the two are then ambiguous.
     *
     * @param bean a bean that is a {@code LargeLanguageModel}
     */
    @Registration(types = LargeLanguageModel.class)
    public void modelBean(BeanInfo bean) {
        boolean ours = LARGE_LANGUAGE_MODEL_BEAN_NAME.equals(bean.name());
        boolean unqualified = bean.qualifiers().stream()
                .anyMatch(qualifier -> qualifier.name().equals(Default.class.getName()));
        if (!ours && unqualified) {
            applicationProvidesModel = true;
        }
    }

    /**
     * Registers the observer of each agent, the {@link AgentRunner} and the {@code LargeLanguageModel}, and reports the
     * agents that are not valid.
     *
     * @param components where synthetic beans and observers are registered
     * @param types builds the observed types
     * @param messages where errors are reported
     */
    @Synthesis
    public void registerAgents(SyntheticComponents components, Types types, Messages messages) {
        // The bean another one specializes is not enabled: the events are for the one that takes its place
        agentScopes.keySet().removeAll(specializedClassNames);
        for (String className : agentClassNames) {
            if (!agentScopes.containsKey(className) && !specializedClassNames.contains(className)) {
                messages.warn("Jakarta Agentic AI: " + className + " is annotated with @Agent and is not an enabled"
                        + " bean (vetoed, an alternative that is not selected, ...): no event triggers it");
            }
        }
        List<Class<?>> valid = new ArrayList<>();
        agentScopes.forEach((className, scopeName) -> {
            Class<?> agentClass = load(className);
            Class<? extends Annotation> scope = loadAnnotation(scopeName);
            if (agentClass == null || scope == null) {
                messages.error("Jakarta Agentic AI: the class of agent " + className + ", or its scope " + scopeName
                        + ", cannot be loaded when the application is built");
                return;
            }
            try {
                ContainerView container = () -> scope;
                AgentMetadata agent = AgentMetadataReader.read(agentClass, container);
                agent.errors().forEach(error -> messages.error("Jakarta Agentic AI: " + error));
                List<String> settingsProblems = LangChain4jLargeLanguageModel.settingsProblems(agentClass);
                settingsProblems.forEach(error -> messages.error("Jakarta Agentic AI: " + error));
                if (agent.isValid() && settingsProblems.isEmpty()) {
                    registerObserver(components, types, agent);
                    valid.add(agentClass);
                }
            } catch (IllegalArgumentException | LinkageError e) {
                // A type of a method of the agent that cannot be loaded, an event type that cannot be observed
                messages.error("Jakarta Agentic AI: agent " + className + " cannot be read: " + e.getMessage());
            }
        });

        // What the container does with the exception of such an observer, see AgentTriggerObserver
        components.addObserver(ObserverExceptionProbe.Probe.class).observeWith(ObserverExceptionProbe.Observer.class);
        components.addObserver(Startup.class).observeWith(AgentRunnerCreator.AtStartup.class);

        components
                .addBean(AgentRunner.class)
                .type(AgentRunner.class)
                .scope(Singleton.class)
                .name(AGENT_RUNNER_BEAN_NAME)
                .withParam(AgentRunnerCreator.AGENT_CLASSES, valid.toArray(Class<?>[]::new))
                .createWith(AgentRunnerCreator.class)
                .disposeWith(AgentRunnerCreator.Disposer.class);

        if (!applicationProvidesModel) {
            components
                    .addBean(LargeLanguageModel.class)
                    .type(LargeLanguageModel.class)
                    .scope(ApplicationScoped.class)
                    .name(LARGE_LANGUAGE_MODEL_BEAN_NAME)
                    .createWith(LargeLanguageModelCreator.class)
                    .disposeWith(LargeLanguageModelCreator.Disposer.class);
        }
        LOGGER.log(Level.FINE, "Jakarta Agentic AI: {0} agent(s)", valid.size());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void registerObserver(SyntheticComponents components, Types types, AgentMetadata agent) {
        TriggerMethod trigger = agent.trigger();
        SyntheticObserverBuilder builder = trigger.eventType() instanceof Class<?> eventClass
                ? components.addObserver(eventClass)
                : components.addObserver(observedType(types, trigger.eventType(), true));
        builder.declaringClass(agent.agentClass())
                .priority(trigger.priority())
                .async(trigger.async())
                .transactionPhase(trigger.transactionPhase())
                .withParam(AgentTriggerObserver.AGENT_CLASS, agent.agentClass());
        for (Annotation qualifier : trigger.qualifiers()) {
            builder.qualifier(qualifier);
        }
        // Whether the agent exists already, for a trigger that only applies then, is the business of the engine
        builder.observeWith(AgentTriggerObserver.class);
    }

    /**
     * The type of an event, as the container wants it.
     *
     * @param topLevel whether the type is the observed type itself, which cannot be a wildcard
     * @throws IllegalArgumentException for a type that cannot be observed through this extension
     */
    static jakarta.enterprise.lang.model.types.Type observedType(
            Types types, java.lang.reflect.Type type, boolean topLevel) {
        if (type instanceof Class<?> clazz) {
            return types.of(clazz);
        }
        if (type instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> raw) {
            java.lang.reflect.Type[] arguments = parameterized.getActualTypeArguments();
            jakarta.enterprise.lang.model.types.Type[] modelArguments =
                    new jakarta.enterprise.lang.model.types.Type[arguments.length];
            for (int i = 0; i < arguments.length; i++) {
                modelArguments[i] = observedType(types, arguments[i], false);
            }
            return types.parameterized(raw, modelArguments);
        }
        if (type instanceof GenericArrayType array) {
            int dimensions = 1;
            java.lang.reflect.Type component = array.getGenericComponentType();
            while (component instanceof GenericArrayType nested) {
                dimensions++;
                component = nested.getGenericComponentType();
            }
            return types.ofArray(observedType(types, component, false), dimensions);
        }
        if (type instanceof WildcardType wildcard && !topLevel) {
            if (wildcard.getLowerBounds().length > 0) {
                return types.wildcardWithLowerBound(observedType(types, wildcard.getLowerBounds()[0], false));
            }
            java.lang.reflect.Type[] upperBounds = wildcard.getUpperBounds();
            return upperBounds.length == 0 || upperBounds[0] == Object.class
                    ? types.wildcardUnbounded()
                    : types.wildcardWithUpperBound(observedType(types, upperBounds[0], false));
        }
        // A type variable: the build-compatible API has no way to say it
        throw new IllegalArgumentException("the event type of its @Trigger method has " + type.getTypeName()
                + ", which an observer registered when the application is built cannot observe: use a class, or a"
                + " parameterized type whose arguments are classes or wildcards");
    }

    private static Class<?> load(String className) {
        try {
            return Class.forName(className, false, Thread.currentThread().getContextClassLoader());
        } catch (ClassNotFoundException | LinkageError e) {
            LOGGER.log(Level.FINE, "Class " + className + " cannot be loaded", e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<? extends Annotation> loadAnnotation(String className) {
        Class<?> loaded = load(className);
        return loaded != null && loaded.isAnnotation() ? (Class<? extends Annotation>) loaded : null;
    }
}
