package dev.langchain4j.cdi.agenticai.metadata;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.Decision;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Outcome;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.annotation.Priority;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.NormalScope;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.enterprise.event.Reception;
import jakarta.enterprise.inject.Stereotype;
import jakarta.inject.Qualifier;
import jakarta.inject.Scope;
import java.lang.annotation.Annotation;
import java.lang.annotation.Inherited;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Reads the {@link AgentMetadata} of a class annotated with {@code jakarta.ai.agent.Agent}: its name, its workflow
 * methods in execution order, and what the specification makes a deployment error.
 */
public final class AgentMetadataReader {

    private static final Logger LOGGER = Logger.getLogger(AgentMetadataReader.class.getName());

    /**
     * The annotation of the exception handlers, {@code HandleException} in 1.0.0-M1: should it be renamed again, this
     * is the only place to change.
     */
    private static final Class<? extends Annotation> EXCEPTION_HANDLER = OnException.class;

    private static final Map<Phase, Class<? extends Annotation>> PHASE_ANNOTATIONS = phaseAnnotations();

    private AgentMetadataReader() {}

    /**
     * @param method a method
     * @return whether the method carries one of the annotations of the workflow: a phase or an exception handler
     */
    public static boolean isWorkflowMethod(Method method) {
        return method.isAnnotationPresent(EXCEPTION_HANDLER)
                || PHASE_ANNOTATIONS.values().stream().anyMatch(method::isAnnotationPresent);
    }

    private static Map<Phase, Class<? extends Annotation>> phaseAnnotations() {
        Map<Phase, Class<? extends Annotation>> annotations = new EnumMap<>(Phase.class);
        annotations.put(Phase.TRIGGER, Trigger.class);
        annotations.put(Phase.DECISION, Decision.class);
        annotations.put(Phase.ACTION, Action.class);
        annotations.put(Phase.OUTCOME, Outcome.class);
        annotations.put(Phase.EXCEPTION_HANDLER, EXCEPTION_HANDLER);
        return annotations;
    }

    /**
     * Reads the metadata of an agent from its class alone, see {@link #read(Class, ContainerView)}. Without the
     * container, the scope is the one the annotations of the class give it, and a {@code @Trigger} method without
     * {@code @Observes} parameter must have a single parameter that is not the {@code LargeLanguageModel}.
     *
     * @param agentClass a class annotated with {@code jakarta.ai.agent.Agent}
     * @return the metadata of the agent
     * @throws IllegalArgumentException when the class is not annotated with {@code jakarta.ai.agent.Agent}
     */
    public static AgentMetadata read(Class<?> agentClass) {
        return read(agentClass, null);
    }

    /**
     * Reads the metadata of an agent class. Never fails for an invalid agent: the problems are returned in
     * {@link AgentMetadata#errors()}.
     *
     * <p>The workflow methods are those the class declares and those it inherits from its superclasses, superclasses
     * first. A method that overrides another replaces it, and is a workflow method only when it is annotated itself;
     * when the method it overrides was one, it runs in its place. The methods of interfaces are not workflow methods.
     *
     * <p>An {@code order} of 0 cannot be told from no {@code order} at all, 0 being the default: an agent that orders
     * its steps starts at 1, or uses {@code @Priority}.
     *
     * @param agentClass a class annotated with {@code jakarta.ai.agent.Agent}; the class of the bean, not of a
     *     container proxy of it
     * @param container what the container knows about the agent, or {@code null} to go by the class alone
     * @return the metadata of the agent
     * @throws IllegalArgumentException when the class is not annotated with {@code jakarta.ai.agent.Agent}
     */
    public static AgentMetadata read(Class<?> agentClass, ContainerView container) {
        Objects.requireNonNull(agentClass, "agentClass");
        Agent agent = agentClass.getAnnotation(Agent.class);
        if (agent == null) {
            throw new IllegalArgumentException(agentClass.getName() + " is not annotated with @Agent");
        }
        String name = name(agentClass, agent);
        List<String> errors = new ArrayList<>();
        Class<? extends Annotation> scope = scope(agentClass, container, errors);

        List<Method> candidates;
        Set<Class<?>> unknownOrder = new HashSet<>();
        try {
            candidates = workflowCandidates(agentClass, unknownOrder);
        } catch (LinkageError e) {
            // A method refers to a class that cannot be loaded: nothing more can be said about this agent
            errors.add(agentClass.getName() + " cannot be inspected, a class its methods refer to is missing: " + e);
            return new AgentMetadata(
                    agentClass, name, agent.description(), scope, null, List.of(), null, List.of(), errors);
        }
        List<PhaseMethod> phases = new ArrayList<>();
        List<Method> observers = new ArrayList<>();
        for (Method method : candidates) {
            List<Phase> declared = phasesOf(method);
            if (declared.size() > 1) {
                errors.add(describe(method) + " is annotated for several phases " + declared
                        + ": a method is at most one phase of the workflow");
            } else if (declared.size() == 1) {
                phases.add(new PhaseMethod(declared.get(0), method));
            }
            if (!declared.contains(Phase.TRIGGER) && !observedParameters(method).isEmpty()) {
                observers.add(method);
            }
        }
        warnAboutInterfacePhases(agentClass, phases);

        TriggerMethod trigger = trigger(agentClass, phases, container, errors);
        PhaseMethod outcome = outcome(agentClass, phases, errors);
        List<ExceptionHandlerMethod> handlers = exceptionHandlers(phases, errors);
        List<PhaseMethod> steps = steps(agentClass, phases, unknownOrder, errors);
        if (scope == WorkflowScoped.class) {
            for (Method observer : observers) {
                errors.add(describe(observer) + " is an observer method, which a @WorkflowScoped agent cannot have:"
                        + " its scope is only active while its own workflow runs. Only the @Trigger method"
                        + " receives events");
            }
            if (trigger != null && trigger.reception() == Reception.IF_EXISTS) {
                errors.add(describe(trigger.method()) + " is only notified if the agent already exists, and a"
                        + " @WorkflowScoped agent never exists before its workflow starts: remove notifyObserver ="
                        + " IF_EXISTS, or make the agent @ApplicationScoped");
            }
        }
        return new AgentMetadata(
                agentClass, name, agent.description(), scope, trigger, steps, outcome, handlers, errors);
    }

    /**
     * @param agentClass a class annotated with {@code jakarta.ai.agent.Agent}
     * @return the name of the agent: {@code @Agent.name()}, or the simple class name with its first letter in lower
     *     case
     * @throws IllegalArgumentException when the class is not annotated with {@code jakarta.ai.agent.Agent}
     */
    public static String agentName(Class<?> agentClass) {
        Agent agent = agentClass.getAnnotation(Agent.class);
        if (agent == null) {
            throw new IllegalArgumentException(agentClass.getName() + " is not annotated with @Agent");
        }
        return name(agentClass, agent);
    }

    private static String name(Class<?> agentClass, Agent agent) {
        if (!agent.name().isBlank()) {
            return agent.name().strip();
        }
        String simpleName = agentClass.getSimpleName();
        if (simpleName.isEmpty()) {
            return agentClass.getName();
        }
        return Character.toLowerCase(simpleName.charAt(0)) + simpleName.substring(1);
    }

    private static List<Phase> phasesOf(Method method) {
        return PHASE_ANNOTATIONS.entrySet().stream()
                .filter(entry -> method.isAnnotationPresent(entry.getValue()))
                .map(Map.Entry::getKey)
                .toList();
    }

    // ---- scope ----

    /**
     * The scope of the agent: the one the container resolved, when it is known. Else it is found the way CDI finds the
     * scope of a bean: the scope the class declares, else the one it inherits from the nearest superclass that declares
     * one, else the default scope of its stereotypes; and when there is none, {@code @WorkflowScoped}.
     */
    private static Class<? extends Annotation> scope(
            Class<?> agentClass, ContainerView container, List<String> errors) {
        Set<Class<? extends Annotation>> scopes = new HashSet<>();
        if (container != null) {
            scopes.add(container.scope());
        } else {
            scopes.addAll(declaredOrInheritedScopes(agentClass));
            String origin = "declares";
            if (scopes.isEmpty()) {
                collectStereotypeScopes(agentClass.getAnnotations(), scopes, new HashSet<>());
                origin = "has stereotypes with";
            }
            if (scopes.isEmpty()) {
                return WorkflowScoped.class;
            }
            if (scopes.size() > 1) {
                errors.add(agentClass.getName() + " " + origin + " several scopes: " + names(scopes));
            }
        }
        for (Class<? extends Annotation> scope : scopes) {
            if (scope != WorkflowScoped.class && scope != ApplicationScoped.class) {
                errors.add(agentClass.getName() + " is @" + scope.getSimpleName()
                        + ": an agent is either @WorkflowScoped (the default) or @ApplicationScoped");
            }
        }
        return scopes.stream().min(Comparator.comparing(Class::getName)).orElseThrow();
    }

    /** The scopes of the class, or those of the nearest superclass that has inheritable ones. */
    private static Set<Class<? extends Annotation>> declaredOrInheritedScopes(Class<?> agentClass) {
        Set<Class<? extends Annotation>> scopes = new HashSet<>();
        for (Class<?> type = agentClass; type != null && scopes.isEmpty(); type = type.getSuperclass()) {
            for (Annotation annotation : type.getDeclaredAnnotations()) {
                Class<? extends Annotation> annotationType = annotation.annotationType();
                if (isScope(annotationType)
                        && (type == agentClass || annotationType.isAnnotationPresent(Inherited.class))) {
                    scopes.add(annotationType);
                }
            }
        }
        return scopes;
    }

    /** Collects the scopes the stereotypes among the annotations declare, directly or through other stereotypes. */
    private static void collectStereotypeScopes(
            Annotation[] annotations,
            Set<Class<? extends Annotation>> scopes,
            Set<Class<? extends Annotation>> visitedStereotypes) {
        for (Annotation annotation : annotations) {
            Class<? extends Annotation> stereotype = annotation.annotationType();
            if (stereotype.isAnnotationPresent(Stereotype.class) && visitedStereotypes.add(stereotype)) {
                for (Annotation declared : stereotype.getAnnotations()) {
                    if (isScope(declared.annotationType())) {
                        scopes.add(declared.annotationType());
                    }
                }
                collectStereotypeScopes(stereotype.getAnnotations(), scopes, visitedStereotypes);
            }
        }
    }

    private static boolean isScope(Class<? extends Annotation> annotationType) {
        return annotationType.isAnnotationPresent(NormalScope.class) || annotationType.isAnnotationPresent(Scope.class);
    }

    // ---- methods ----

    /**
     * The methods that can be phases of the workflow: those of the class and of its superclasses, superclasses first,
     * each class in declaration order. An overridden method is left out; when it is a phase, the method that overrides
     * it takes its place in the order, so that refining a phase in a subclass does not move it. Synthetic methods are
     * left out: the compiler copies the annotations of a method to its bridge methods.
     *
     * @param unknownOrder receives the classes whose declaration order could not be read
     */
    private static List<Method> workflowCandidates(Class<?> agentClass, Set<Class<?>> unknownOrder) {
        Deque<Class<?>> hierarchy = new ArrayDeque<>();
        for (Class<?> type = agentClass; type != null && type != Object.class; type = type.getSuperclass()) {
            hierarchy.push(type);
        }
        List<Class<?>> classes = List.copyOf(hierarchy);
        List<Method> candidates = new ArrayList<>();
        Set<Method> placed = new HashSet<>();
        for (int i = 0; i < classes.size(); i++) {
            List<Class<?>> subclasses = classes.subList(i + 1, classes.size());
            MethodDeclarationOrder.Declared declared = MethodDeclarationOrder.declaredMethods(classes.get(i));
            if (!declared.inDeclarationOrder()) {
                unknownOrder.add(classes.get(i));
            }
            for (Method method : declared.methods()) {
                if (method.isSynthetic() || placed.contains(method)) {
                    continue;
                }
                Method overrider = finalOverrider(method, subclasses);
                if (overrider == null) {
                    candidates.add(method);
                } else if (!phasesOf(method).isEmpty() && placed.add(overrider)) {
                    candidates.add(overrider);
                }
            }
        }
        return candidates;
    }

    /**
     * @param subclasses the subclasses of the declaring class of the method down to the agent class, nearest first
     * @return the method that overrides the method in the agent class, or {@code null} when it is not overridden
     */
    private static Method finalOverrider(Method method, List<Class<?>> subclasses) {
        Method current = method;
        for (Class<?> subclass : subclasses) {
            Method overrider = overriderIn(subclass, current);
            if (overrider != null) {
                current = overrider;
            }
        }
        return current == method ? null : current;
    }

    private static Method overriderIn(Class<?> subclass, Method method) {
        int modifiers = method.getModifiers();
        if (Modifier.isPrivate(modifiers) || Modifier.isStatic(modifiers)) {
            return null;
        }
        boolean packagePrivate = !Modifier.isPublic(modifiers) && !Modifier.isProtected(modifiers);
        if (packagePrivate && !samePackage(subclass, method.getDeclaringClass())) {
            return null;
        }
        Method[] declared = subclass.getDeclaredMethods();
        for (Method other : declared) {
            if (!Modifier.isStatic(other.getModifiers())
                    && !Modifier.isPrivate(other.getModifiers())
                    && other.getName().equals(method.getName())
                    && Arrays.equals(other.getParameterTypes(), method.getParameterTypes())) {
                Method overrider = other.isBridge() ? bridgedMethod(other, declared) : other;
                if (overrider != null) {
                    return overrider;
                }
            }
        }
        return null;
    }

    /**
     * Tells the two kinds of bridge method apart. The compiler adds one beside a method that overrides with other types
     * (a type argument for a type variable, a more specific return type): the inherited method is then overridden, by
     * that method. It also adds one, with nothing beside it, to a public class that inherits a public method from a
     * class that is not public: that bridge only calls the inherited method, which is not overridden.
     *
     * <p>Limit: an overload declared beside such a visibility bridge, whose parameters are subtypes of the bridge's, is
     * taken for the method the bridge stands for.
     *
     * @return the method the bridge stands for, or {@code null} for a bridge that only calls the inherited method
     */
    private static Method bridgedMethod(Method bridge, Method[] declared) {
        Class<?>[] bridgeTypes = bridge.getParameterTypes();
        for (Method candidate : declared) {
            if (candidate.isSynthetic()
                    || !candidate.getName().equals(bridge.getName())
                    || candidate.getParameterCount() != bridgeTypes.length) {
                continue;
            }
            Class<?>[] types = candidate.getParameterTypes();
            boolean bridged = true;
            for (int i = 0; i < types.length && bridged; i++) {
                bridged = bridgeTypes[i].isAssignableFrom(types[i]);
            }
            if (bridged) {
                return candidate;
            }
        }
        return null;
    }

    /** Warns about the phase annotations of interface methods that no phase of the agent stands for. */
    private static void warnAboutInterfacePhases(Class<?> agentClass, List<PhaseMethod> phases) {
        Set<Class<?>> interfaces = new HashSet<>();
        for (Class<?> type = agentClass; type != null; type = type.getSuperclass()) {
            interfaces.addAll(Arrays.asList(type.getInterfaces()));
        }
        for (Class<?> implemented : interfaces) {
            for (Method method : implemented.getMethods()) {
                boolean implementedAsPhase = phases.stream()
                        .map(PhaseMethod::method)
                        .anyMatch(phase -> phase.getName().equals(method.getName())
                                && Arrays.equals(phase.getParameterTypes(), method.getParameterTypes()));
                if (!phasesOf(method).isEmpty() && !implementedAsPhase) {
                    LOGGER.log(
                            Level.WARNING,
                            "{0} is declared by an interface: it is not a phase of the workflow of {1}. Only the"
                                    + " methods of the agent class and of its superclasses are",
                            new Object[] {describe(method), agentClass.getName()});
                }
            }
        }
    }

    private static boolean samePackage(Class<?> one, Class<?> other) {
        return one.getPackageName().equals(other.getPackageName()) && one.getClassLoader() == other.getClassLoader();
    }

    private static List<Integer> observedParameters(Method method) {
        List<Integer> observed = new ArrayList<>();
        Parameter[] parameters = method.getParameters();
        for (int i = 0; i < parameters.length; i++) {
            if (parameters[i].isAnnotationPresent(Observes.class)
                    || parameters[i].isAnnotationPresent(ObservesAsync.class)) {
                observed.add(i);
            }
        }
        return observed;
    }

    private static Set<Annotation> qualifiers(Parameter parameter) {
        Set<Annotation> qualifiers = new LinkedHashSet<>();
        for (Annotation annotation : parameter.getAnnotations()) {
            if (annotation.annotationType().isAnnotationPresent(Qualifier.class)) {
                qualifiers.add(annotation);
            }
        }
        return qualifiers;
    }

    // ---- phases ----

    private static List<PhaseMethod> of(Phase phase, List<PhaseMethod> phases) {
        return phases.stream().filter(method -> method.phase() == phase).toList();
    }

    private static TriggerMethod trigger(
            Class<?> agentClass, List<PhaseMethod> phases, ContainerView container, List<String> errors) {
        List<PhaseMethod> triggers = of(Phase.TRIGGER, phases);
        if (triggers.isEmpty()) {
            errors.add(agentClass.getName() + " has no @Trigger method: an agent has exactly one");
            return null;
        }
        if (triggers.size() > 1) {
            errors.add(agentClass.getName() + " has several @Trigger methods, an agent has exactly one: "
                    + describe(triggers));
            return null;
        }
        Method method = triggers.get(0).method();
        List<Integer> observed = observedParameters(method);
        if (observed.size() > 1) {
            errors.add(
                    describe(method) + " observes several events: a @Trigger method has exactly one event parameter");
            return null;
        }
        if (observed.size() == 1) {
            return new TriggerMethod(method, observed.get(0));
        }
        // No @Observes: the event is the parameter that is not the model
        Parameter[] parameters = method.getParameters();
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < parameters.length; i++) {
            if (!LargeLanguageModel.class.isAssignableFrom(parameters[i].getType())) {
                candidates.add(i);
            }
        }
        if (candidates.isEmpty()) {
            errors.add(describe(method) + " has no event parameter: a @Trigger method takes the event that starts the"
                    + " workflow as a parameter");
            return null;
        }
        if (candidates.size() == 1) {
            // Whatever else it is: the class of an event can be a bean as well
            return new TriggerMethod(method, candidates.get(0));
        }
        // Several: nothing in the class tells the event from a bean. Whether a type is a bean is not asked of the
        // container: the beans that extensions add are not known to it when the agents are read, and a trigger must not
        // observe one type or another depending on that.
        List<Integer> positions = candidates.stream().map(i -> i + 1).toList();
        errors.add(describe(method) + " has several parameters that can be the event that starts the workflow (at"
                + " positions " + positions + "): a @Trigger method has exactly one event parameter. Annotate it with"
                + " @Observes, the other parameters then receive beans");
        return null;
    }

    private static PhaseMethod outcome(Class<?> agentClass, List<PhaseMethod> phases, List<String> errors) {
        List<PhaseMethod> outcomes = of(Phase.OUTCOME, phases);
        if (outcomes.isEmpty()) {
            return null;
        }
        if (outcomes.size() > 1) {
            errors.add(agentClass.getName() + " has several @Outcome methods, an agent has at most one: "
                    + describe(outcomes));
            return null;
        }
        PhaseMethod outcome = outcomes.get(0);
        if (outcome.method().getReturnType() != void.class) {
            errors.add(describe(outcome.method()) + " returns a value: an @Outcome method returns void");
        }
        return outcome;
    }

    /**
     * The exception handlers. A handler declared for the same exception type as one of a superclass replaces it; two
     * handlers of one class for the same exception type are an error, nothing telling which one applies.
     */
    private static List<ExceptionHandlerMethod> exceptionHandlers(List<PhaseMethod> phases, List<String> errors) {
        String annotation = "@" + EXCEPTION_HANDLER.getSimpleName();
        Map<Class<?>, ExceptionHandlerMethod> handlers = new LinkedHashMap<>();
        for (PhaseMethod phase : of(Phase.EXCEPTION_HANDLER, phases)) {
            Method method = phase.method();
            if (method.getReturnType() != void.class) {
                errors.add(describe(method) + " returns a value: an " + annotation + " method returns void");
            }
            Class<?>[] parameterTypes = method.getParameterTypes();
            if (parameterTypes.length == 0 || !Throwable.class.isAssignableFrom(parameterTypes[0])) {
                errors.add(describe(method) + " does not take an exception as its first parameter: the type of the"
                        + " first parameter of an " + annotation + " method is the exception it handles");
                continue;
            }
            ExceptionHandlerMethod handler =
                    new ExceptionHandlerMethod(method, parameterTypes[0].asSubclass(Throwable.class));
            ExceptionHandlerMethod previous = handlers.get(handler.exceptionType());
            if (previous != null && previous.method().getDeclaringClass() == method.getDeclaringClass()) {
                errors.add(describe(previous.method()) + " and " + describe(method) + " both handle "
                        + handler.exceptionType().getName() + ": an agent has one " + annotation
                        + " method for an exception type");
            }
            // Superclasses come first: the handler of a subclass replaces the one it inherits for the same type
            handlers.put(handler.exceptionType(), handler);
        }
        return List.copyOf(handlers.values());
    }

    /**
     * Sorts the decisions and actions: by {@code @Priority} when a method has one, else by the {@code order} of its
     * annotation, lowest first; methods with the same position, and those of an agent that orders none of its methods,
     * run in declaration order. An agent orders all of its decisions and actions or none of them.
     */
    private static List<PhaseMethod> steps(
            Class<?> agentClass, List<PhaseMethod> phases, Set<Class<?>> unknownOrder, List<String> errors) {
        List<PhaseMethod> steps = new ArrayList<>(phases.stream()
                .filter(method -> method.phase() == Phase.DECISION || method.phase() == Phase.ACTION)
                .toList());
        List<PhaseMethod> ordered =
                steps.stream().filter(step -> isOrdered(step.method())).toList();
        if (!ordered.isEmpty() && ordered.size() < steps.size()) {
            List<PhaseMethod> unordered =
                    steps.stream().filter(step -> !ordered.contains(step)).toList();
            errors.add(agentClass.getName() + " orders some of its @Decision and @Action methods (" + describe(ordered)
                    + ") and not the others (" + describe(unordered) + "): order all of them, or none to run them in"
                    + " declaration order. An order of 0 is the default and counts as no order: start at 1, or use"
                    + " @Priority, whose value can be 0");
            return steps;
        }
        requireKnownDeclarationOrder(steps, unknownOrder, errors);
        if (!ordered.isEmpty()) {
            steps.sort(Comparator.comparingInt(step -> position(step.method())));
        }
        return steps;
    }

    /**
     * Refuses to guess: when the declaration order of a class could not be read, and two of its steps rely on it (none
     * is ordered, or they have the same position), the order they would run in is not the one the source shows.
     */
    private static void requireKnownDeclarationOrder(
            List<PhaseMethod> steps, Set<Class<?>> unknownOrder, List<String> errors) {
        for (Class<?> type : unknownOrder) {
            List<PhaseMethod> declared = steps.stream()
                    .filter(step -> step.method().getDeclaringClass() == type)
                    .toList();
            long positions = declared.stream()
                    .filter(step -> isOrdered(step.method()))
                    .map(step -> position(step.method()))
                    .distinct()
                    .count();
            if (declared.size() > 1 && positions < declared.size()) {
                errors.add("The order in which " + type.getName() + " declares its methods cannot be read (its class"
                        + " file is not available), and " + describe(declared) + " rely on it: give each of them a"
                        + " distinct order or @Priority");
            }
        }
    }

    private static boolean isOrdered(Method method) {
        return method.isAnnotationPresent(Priority.class) || order(method) != 0;
    }

    private static int position(Method method) {
        Priority priority = method.getAnnotation(Priority.class);
        return priority != null ? priority.value() : order(method);
    }

    private static int order(Method method) {
        Decision decision = method.getAnnotation(Decision.class);
        if (decision != null) {
            return decision.order();
        }
        Action action = method.getAnnotation(Action.class);
        return action != null ? action.order() : 0;
    }

    // ---- messages ----

    private static String describe(Method method) {
        StringBuilder description = new StringBuilder(method.getDeclaringClass().getName())
                .append('.')
                .append(method.getName())
                .append('(');
        Class<?>[] parameterTypes = method.getParameterTypes();
        for (int i = 0; i < parameterTypes.length; i++) {
            description.append(i == 0 ? "" : ", ").append(parameterTypes[i].getSimpleName());
        }
        return description.append(')').toString();
    }

    private static String describe(List<PhaseMethod> methods) {
        return String.join(
                ", ", methods.stream().map(method -> describe(method.method())).toList());
    }

    private static String names(Set<Class<? extends Annotation>> annotations) {
        return String.join(
                ", ",
                annotations.stream()
                        .map(annotation -> "@" + annotation.getSimpleName())
                        .sorted()
                        .toList());
    }
}
