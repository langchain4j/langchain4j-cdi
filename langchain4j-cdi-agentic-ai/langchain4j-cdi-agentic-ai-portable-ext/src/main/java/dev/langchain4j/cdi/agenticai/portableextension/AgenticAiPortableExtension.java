package dev.langchain4j.cdi.agenticai.portableextension;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.llm.LangChain4jLargeLanguageModel;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadata;
import dev.langchain4j.cdi.agenticai.metadata.AgentMetadataReader;
import dev.langchain4j.cdi.agenticai.metadata.ContainerView;
import dev.langchain4j.cdi.agenticai.metadata.Phase;
import dev.langchain4j.cdi.agenticai.metadata.PhaseMethod;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowContext;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowConversationSource;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowEngine;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.Specializes;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.inject.spi.AfterBeanDiscovery;
import jakarta.enterprise.inject.spi.AfterDeploymentValidation;
import jakarta.enterprise.inject.spi.AnnotatedType;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.BeforeShutdown;
import jakarta.enterprise.inject.spi.DefinitionException;
import jakarta.enterprise.inject.spi.DeploymentException;
import jakarta.enterprise.inject.spi.Extension;
import jakarta.enterprise.inject.spi.ProcessAnnotatedType;
import jakarta.enterprise.inject.spi.ProcessBean;
import jakarta.enterprise.inject.spi.ProcessManagedBean;
import jakarta.enterprise.inject.spi.ProcessSessionBean;
import jakarta.enterprise.inject.spi.WithAnnotations;
import jakarta.enterprise.inject.spi.configurator.AnnotatedTypeConfigurator;
import jakarta.enterprise.util.Nonbinding;
import jakarta.inject.Named;
import jakarta.inject.Singleton;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Portable CDI extension for Jakarta Agentic AI, for the Jakarta EE servers (WildFly, GlassFish, Liberty) and Weld.
 *
 * <p>For each class annotated with {@code jakarta.ai.agent.Agent} it:
 *
 * <ul>
 *   <li>makes the agent {@code @WorkflowScoped} when it declares no scope, and gives it its agent name as bean name
 *       when it has none;
 *   <li>takes the place of the container as the observer of the triggering event: the parameters of the
 *       {@code @Trigger} method lose their {@code @Observes} annotation, and an observer registered here starts the
 *       workflow instead. This is what lets a {@code @WorkflowScoped} agent be triggered, its scope not being active
 *       when the event is fired, and what gives the workflow its decisions, outcome and exception handlers;
 *   <li>reports what makes the agent invalid as deployment problems, once the container knows which agents are enabled
 *       beans and what their scope is.
 * </ul>
 *
 * It also registers the context of {@code @WorkflowScoped}, and a {@code LargeLanguageModel} bean when the application
 * has none. A model that another extension registers is not known when that decision is taken: to use such a model, or
 * any other in place of ours, make it an alternative with a priority.
 *
 * <p>{@code @Agent} is a stereotype whose default scope is {@code @WorkflowScoped}, so a bean defining annotation where
 * the container knows it as one: an agent without scope of its own is {@code @WorkflowScoped} by the stereotype.
 *
 * <p>An agent is a managed bean: an agent that is a session bean is a deployment problem.
 *
 * <p>The supported packaging is the one where this extension sees the beans of the agents: its jars in the
 * {@code WEB-INF/lib} of the web application that has the agents, or on the class path of the application. In the
 * {@code lib} directory of an enterprise archive it would not see the beans of the web modules, and as a module shared
 * by several applications of a server, the workflows of one application could meet those of another.
 */
public class AgenticAiPortableExtension implements Extension {

    private static final Set<String> SESSION_BEAN_ANNOTATIONS =
            Set.of("jakarta.ejb.Stateless", "jakarta.ejb.Stateful", "jakarta.ejb.Singleton");

    private static final Logger LOGGER = Logger.getLogger(AgenticAiPortableExtension.class.getName());

    /** The classes annotated with {@code @Agent} that the container can make beans of. */
    private final Set<Class<?>> agentClasses = new HashSet<>();

    /** The agent classes that were given their agent name as bean name. */
    private final Set<Class<?>> namedHere = new HashSet<>();

    /** The beans of the agents that are enabled, in the order the container processed them. */
    private final Map<Class<?>, Bean<?>> agentBeans = new LinkedHashMap<>();

    /** The valid agents, whose workflows are registered. */
    private final List<AgentMetadata> agents = new ArrayList<>();

    private boolean applicationProvidesModel;

    /**
     * Every bean the container announced, until the deployment is validated: the manager an extension is given does not
     * see the beans of every archive on some servers (Payara).
     */
    private final List<Bean<?>> announcedBeans = new ArrayList<>();

    private WorkflowEngine engine;

    /**
     * What makes agents invalid, found while the beans are discovered. The specification calls them deployment errors,
     * which {@code AfterBeanDiscovery} cannot report: they are reported in {@code AfterDeploymentValidation}.
     */
    private final List<String> agentProblems = new ArrayList<>();

    <T> void processAgent(
            @Observes @WithAnnotations(Agent.class) ProcessAnnotatedType<T> event, BeanManager beanManager) {
        AnnotatedType<T> type = event.getAnnotatedType();
        Class<T> agentClass = type.getJavaClass();
        if (!agentClass.isAnnotationPresent(Agent.class)
                || agentClass.isInterface()
                || Modifier.isAbstract(agentClass.getModifiers())) {
            // Annotated on a member only, or not a class the container can make a bean of
            return;
        }
        agentClasses.add(agentClass);

        AnnotatedTypeConfigurator<T> configurator = event.configureAnnotatedType();
        // A session bean is refused later, with a message of ours: the container would refuse the scope first
        if (!isSessionBean(type) && !declaresScope(type.getAnnotations(), beanManager, new HashSet<>())) {
            configurator.add(WorkflowScoped.Literal.INSTANCE);
        }
        // A specializing bean takes the name of the bean it specializes, and may not declare one
        if (!type.isAnnotationPresent(Named.class) && !type.isAnnotationPresent(Specializes.class)) {
            configurator.add(NamedLiteral.of(AgentMetadataReader.agentName(agentClass)));
            namedHere.add(agentClass);
        }
        // Whether the agent is valid is checked later: an observer the container would reject is left as it is
        configurator
                .filterMethods(method -> method.isAnnotationPresent(Trigger.class))
                .forEach(method -> method.params()
                        .forEach(parameter -> parameter.remove(AgenticAiPortableExtension::isObserverAnnotation)));
        LOGGER.log(Level.FINE, "Jakarta agent class discovered: {0}", agentClass.getName());
    }

    /** Whether annotations give a bean a scope, directly or as the default scope of a stereotype. */
    /** By name: the Enterprise Beans API is not there in every container. */
    private static boolean isSessionBean(AnnotatedType<?> type) {
        return type.getAnnotations().stream()
                .map(annotation -> annotation.annotationType().getName())
                .anyMatch(SESSION_BEAN_ANNOTATIONS::contains);
    }

    private static boolean declaresScope(
            Set<Annotation> annotations, BeanManager beanManager, Set<Class<? extends Annotation>> visited) {
        for (Annotation annotation : annotations) {
            Class<? extends Annotation> annotationType = annotation.annotationType();
            if (beanManager.isScope(annotationType) || beanManager.isNormalScope(annotationType)) {
                return true;
            }
            if (beanManager.isStereotype(annotationType)
                    && visited.add(annotationType)
                    && declaresScope(beanManager.getStereotypeDefinition(annotationType), beanManager, visited)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isObserverAnnotation(Annotation annotation) {
        return annotation.annotationType() == Observes.class || annotation.annotationType() == ObservesAsync.class;
    }

    /** Keeps the bean of each agent: an agent that is vetoed, or an alternative that is not selected, has none. */
    <T> void processAgentBean(@Observes ProcessManagedBean<T> event) {
        Class<?> beanClass = event.getBean().getBeanClass();
        if (!agentClasses.contains(beanClass)) {
            return;
        }
        if (event instanceof ProcessSessionBean) {
            // The phases are invoked reflectively on the instance of the bean, which a session bean does not give, and
            // the EJB container wraps what a business method throws before a handler of the agent could see it
            agentProblems.add("agent " + beanClass.getName()
                    + " is a session bean, which this implementation does not support. Make it a managed bean, and"
                    + " inject the session beans it needs");
            return;
        }
        agentBeans.put(beanClass, event.getBean());
    }

    /**
     * Notes whether the application brings its own {@code LargeLanguageModel} for the injection points without
     * qualifier: ours then stays out of the way. A model that only has qualifiers of its own leaves ours in place.
     */
    <T> void processModelBean(@Observes ProcessBean<T> event) {
        Bean<T> bean = event.getBean();
        announcedBeans.add(bean);
        if (bean.getTypes().contains(LargeLanguageModel.class)
                && bean.getQualifiers().contains(Default.Literal.INSTANCE)) {
            applicationProvidesModel = true;
        }
    }

    void afterBeanDiscovery(@Observes AfterBeanDiscovery event, BeanManager beanManager) {
        event.addContext(new WorkflowContext());

        engine = new WorkflowEngine(beanManager);
        agentBeans.forEach((agentClass, bean) -> {
            AgentMetadata metadata = AgentMetadataReader.read(agentClass, containerView(bean));
            agentProblems.addAll(metadata.errors());
            agentProblems.addAll(LangChain4jLargeLanguageModel.settingsProblems(agentClass));
            if (namedHere.contains(agentClass)) {
                // Reported now, before the container finds the ambiguous name itself and says less
                nameClash(metadata.name(), beanManager)
                        .ifPresent(error ->
                                event.addDefinitionError(new DefinitionException("Jakarta Agentic AI: " + error)));
            }
            if (metadata.isValid()) {
                agents.add(metadata);
                engine.register(metadata, bean);
                warnAboutPrivatePhases(metadata, beanManager);
                event.addObserverMethod(new TriggerObserver(engine, metadata, bean));
                LOGGER.log(Level.FINE, "Jakarta agent {0} registered: {1}", new Object[] {
                    metadata.name(), agentClass.getName()
                });
            }
        });

        // For the code that runs agents itself, and the bridge that makes them sub-agents of LangChain4j topologies
        WorkflowEngine workflowEngine = engine;
        event.<AgentRunner>addBean()
                .beanClass(WorkflowEngine.class)
                .types(AgentRunner.class, Object.class)
                .scope(Singleton.class)
                .createWith(context -> workflowEngine);

        if (!applicationProvidesModel
                && beanManager.getBeans(LargeLanguageModel.class).isEmpty()) {
            event.<LargeLanguageModel>addBean()
                    .beanClass(LangChain4jLargeLanguageModel.class)
                    // The interface only: the implementation class is final, and a normal scoped bean is proxied
                    .types(LargeLanguageModel.class, Object.class)
                    .scope(ApplicationScoped.class)
                    .produceWith(lookup -> new LangChain4jLargeLanguageModel(lookup, new WorkflowConversationSource())
                            .asBeanInstance())
                    .disposeWith((model, lookup) ->
                            model.unwrap(LangChain4jLargeLanguageModel.class).close());
        }
    }

    /**
     * Reports the invalid agents, refuses an application that also has the build-compatible extension of this
     * implementation at work, and reports the parameters of the workflow methods that no bean can be given to. Only now
     * are all the beans of the application known, those that other extensions register included.
     */
    void afterDeploymentValidation(@Observes AfterDeploymentValidation event, BeanManager beanManager) {
        agentProblems.forEach(
                problem -> event.addDeploymentProblem(new DeploymentException("Jakarta Agentic AI: " + problem)));
        agentProblems.clear();
        if (!beanManager.getBeans(WorkflowEngine.AGENT_RUNNER_BEAN_NAME).isEmpty()) {
            // Every trigger would have two observers, and the application two engines
            event.addDeploymentProblem(new DeploymentException("Jakarta Agentic AI: the application has both"
                    + " langchain4j-cdi-agentic-ai-portable-ext and langchain4j-cdi-agentic-ai-build-compatible-ext,"
                    + " and this container runs both kinds of extensions. Keep one of them"));
            return;
        }
        for (AgentMetadata agent : agents) {
            for (PhaseMethod phase : agent.phases()) {
                Method method = phase.method();
                Type[] types = method.getGenericParameterTypes();
                for (int i = 0; i < types.length; i++) {
                    Set<Annotation> qualifiers = phase.qualifiers(i);
                    // A parameter with qualifiers is a bean and nothing else; the built-in beans (Instance, Event,
                    // ...) are not looked up this way
                    if (qualifiers.isEmpty()
                            || isEventParameter(agent, phase, i)
                            || method.getParameterTypes()[i].getName().startsWith("jakarta.")) {
                        continue;
                    }
                    if (!isBean(beanManager, types[i], qualifiers)
                            && !isAnnounced(announcedBeans, types[i], qualifiers)) {
                        event.addDeploymentProblem(new DeploymentException("Jakarta Agentic AI: parameter " + (i + 1)
                                + " of " + method.getDeclaringClass().getName() + "." + method.getName()
                                + ", a workflow method of agent " + agent.name() + ", cannot be resolved: no bean has"
                                + " the type " + types[i].getTypeName() + " and the qualifiers " + qualifiers));
                    }
                }
            }
        }
        announcedBeans.clear();
    }

    private static boolean isEventParameter(AgentMetadata agent, PhaseMethod phase, int index) {
        return phase.phase() == Phase.TRIGGER && index == agent.trigger().eventParameterIndex();
    }

    private static boolean isBean(BeanManager beanManager, Type type, Set<Annotation> qualifiers) {
        try {
            return !beanManager
                    .getBeans(type, qualifiers.toArray(Annotation[]::new))
                    .isEmpty();
        } catch (IllegalArgumentException e) {
            // Not a type a bean can have, a type variable for instance
            return false;
        }
    }

    /**
     * Whether the container announced a bean for a parameter the manager of this extension has no bean for. The type is
     * compared exactly when it is a class and by its class otherwise, and a qualifier by its binding members: a bean
     * that passes here and that the application cannot be given after all is reported when the workflow runs.
     */
    static boolean isAnnounced(Collection<? extends Bean<?>> announced, Type type, Set<Annotation> qualifiers) {
        Class<?> raw = rawClass(type);
        if (raw == null) {
            return false;
        }
        return announced.stream()
                .anyMatch(bean -> bean.getTypes().stream().anyMatch(beanType -> rawClass(beanType) == raw)
                        && qualifiers.stream()
                                .allMatch(wanted -> bean.getQualifiers().stream()
                                        .anyMatch(declared -> sameQualifier(wanted, declared))));
    }

    private static Class<?> rawClass(Type type) {
        if (type instanceof Class<?> raw) {
            return raw;
        }
        return type instanceof ParameterizedType parameterized && parameterized.getRawType() instanceof Class<?> raw
                ? raw
                : null;
    }

    /** Two qualifiers are the same when their members that are not {@code @Nonbinding} are. */
    private static boolean sameQualifier(Annotation wanted, Annotation declared) {
        if (wanted.annotationType() != declared.annotationType()) {
            return false;
        }
        for (Method member : wanted.annotationType().getDeclaredMethods()) {
            if (member.isAnnotationPresent(Nonbinding.class)) {
                continue;
            }
            try {
                member.setAccessible(true);
                Object one = member.invoke(wanted);
                Object other = member.invoke(declared);
                if (!Objects.deepEquals(one, other)) {
                    return false;
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                // Cannot be compared: left to the container, when the workflow runs
                return true;
            }
        }
        return true;
    }

    /**
     * A private method is invoked on the instance of the agent without going through the interceptors of the container:
     * worth a warning when the agent or the method has interceptor bindings.
     */
    private static void warnAboutPrivatePhases(AgentMetadata agent, BeanManager beanManager) {
        boolean classIntercepted = hasInterceptorBinding(agent.agentClass().getAnnotations(), beanManager);
        for (PhaseMethod phase : agent.phases()) {
            Method method = phase.method();
            if (Modifier.isPrivate(method.getModifiers())
                    && (classIntercepted || hasInterceptorBinding(method.getAnnotations(), beanManager))) {
                LOGGER.log(
                        Level.WARNING,
                        "Workflow method {0}.{1} of agent {2} is private: the interceptors of the agent do not apply"
                                + " to it. Make it at least package-private",
                        new Object[] {method.getDeclaringClass().getName(), method.getName(), agent.name()});
            }
        }
    }

    private static boolean hasInterceptorBinding(Annotation[] annotations, BeanManager beanManager) {
        for (Annotation annotation : annotations) {
            Class<? extends Annotation> annotationType = annotation.annotationType();
            if (beanManager.isInterceptorBinding(annotationType)) {
                return true;
            }
            if (beanManager.isStereotype(annotationType)
                    && hasInterceptorBinding(
                            beanManager.getStereotypeDefinition(annotationType).toArray(Annotation[]::new),
                            beanManager)) {
                return true;
            }
        }
        return false;
    }

    void beforeShutdown(@Observes BeforeShutdown event) {
        if (engine != null) {
            engine.close();
        }
    }

    /**
     * Agents are given their agent name as bean name: tells when that name is the name of another bean as well, which
     * the container would report without a word about agents.
     *
     * @return the error, empty when the name designates one bean, as it does when an alternative takes it over
     */
    private static Optional<String> nameClash(String name, BeanManager beanManager) {
        Set<Bean<?>> named = beanManager.getBeans(name);
        if (named.size() < 2) {
            return Optional.empty();
        }
        try {
            beanManager.resolve(named);
            return Optional.empty();
        } catch (AmbiguousResolutionException e) {
            return Optional.of("Several beans are named \"" + name + "\", the name of an agent: "
                    + named.stream()
                            .map(bean -> bean.getBeanClass().getName())
                            .sorted()
                            .toList()
                    + ". Give the agent another name with @Agent(name = ...), or a bean name of its own with"
                    + " @Named");
        }
    }

    /**
     * What the container knows of an agent, now that the beans of the application are discovered. The beans that other
     * extensions register at this same stage are not all known yet: a trigger that takes one of them as a parameter
     * needs {@code @Observes} on its event parameter.
     */
    private static ContainerView containerView(Bean<?> bean) {
        return bean::getScope;
    }
}
