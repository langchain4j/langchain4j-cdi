package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.metadata.Phase;
import dev.langchain4j.cdi.agenticai.metadata.PhaseMethod;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.UnsatisfiedResolutionException;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.InjectionPoint;
import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.Optional;
import java.util.Set;

/**
 * Finds the arguments of a workflow method. A parameter receives, in this order of preference:
 *
 * <ol>
 *   <li>the triggering event, when it is of the type of the parameter;
 *   <li>the value most recently returned by an earlier phase that is of that type;
 *   <li>in an exception handler, the exception, when it is of that type;
 *   <li>a CDI bean of that type, {@code LargeLanguageModel} included.
 * </ol>
 *
 * A value suits a parameter when it is an instance of its class; see {@link DefaultWorkflowState#find(Type)} for
 * parameterized types. A parameter with qualifiers is a CDI bean and nothing else, and so is one annotated
 * {@code @Default}. The event parameter of the trigger always receives the event, and the first parameter of an
 * exception handler always receives the exception.
 */
final class ParameterResolver {

    private static final Set<Annotation> DEFAULT = Set.of(Default.Literal.INSTANCE);

    private final BeanManager beanManager;

    ParameterResolver(BeanManager beanManager) {
        this.beanManager = beanManager;
    }

    /**
     * @param phase the method to find the arguments of
     * @param agentBean the bean of the agent: the bean that the injection points of the parameters belong to
     * @param run the run in progress
     * @param exception the exception being handled, {@code null} outside an exception handler
     * @param dependents receives the {@code @Dependent} beans created for the parameters, for the caller to release
     *     after the invocation
     * @return the arguments, in the order of the parameters
     * @throws UnsatisfiedResolutionException when nothing can be given to a parameter
     */
    Object[] resolve(
            PhaseMethod phase,
            Bean<?> agentBean,
            DefaultWorkflowRun run,
            Throwable exception,
            CreationalContext<?> dependents) {
        Method method = phase.method();
        Type[] types = method.getGenericParameterTypes();
        Object[] arguments = new Object[types.length];
        for (int i = 0; i < types.length; i++) {
            if (phase.phase() == Phase.TRIGGER && i == run.agent().trigger().eventParameterIndex()) {
                arguments[i] = run.state().event();
            } else if (phase.phase() == Phase.EXCEPTION_HANDLER && i == 0) {
                arguments[i] = exception;
            } else {
                arguments[i] = resolve(phase, i, types[i], agentBean, run, exception, dependents);
            }
        }
        return arguments;
    }

    private Object resolve(
            PhaseMethod phase,
            int index,
            Type type,
            Bean<?> agentBean,
            DefaultWorkflowRun run,
            Throwable exception,
            CreationalContext<?> dependents) {
        Method method = phase.method();
        Set<Annotation> qualifiers = phase.qualifiers(index);
        if (qualifiers.isEmpty()) {
            Optional<Object> known = run.state().find(type);
            if (known.isPresent()) {
                return known.get();
            }
            if (method.getParameterTypes()[index].isInstance(exception)) {
                return exception;
            }
        }
        // As an injection point, and not by a lookup of the type: Instance and Event parameters, and the beans whose
        // producer takes the injection point, depend on it
        InjectionPoint injectionPoint = new ParameterInjectionPoint(
                method, index, type, qualifiers.isEmpty() ? DEFAULT : qualifiers, agentBean);
        // The container of the application first: the manager of an extension does not see every bean on some servers
        BeanManager application = ApplicationBeans.manager();
        UnsatisfiedResolutionException notInTheApplication = null;
        if (application != null) {
            try {
                return application.getInjectableReference(injectionPoint, dependents);
            } catch (UnsatisfiedResolutionException e) {
                notInTheApplication = e;
            }
        }
        try {
            return beanManager.getInjectableReference(injectionPoint, dependents);
        } catch (UnsatisfiedResolutionException e) {
            if (notInTheApplication != null) {
                e.addSuppressed(notInTheApplication);
            }
            UnsatisfiedResolutionException unsatisfied = new UnsatisfiedResolutionException("Parameter " + (index + 1)
                    + " of " + method.getDeclaringClass().getName() + "." + method.getName() + ", of type "
                    + type.getTypeName()
                    + (qualifiers.isEmpty()
                            ? ", cannot be resolved: it is neither the triggering event, nor a value returned by an"
                                    + " earlier phase of the workflow, nor a CDI bean"
                            : " with qualifiers " + qualifiers + ", cannot be resolved: no CDI bean has that type"
                                    + " and these qualifiers")
                    + removedBeanHint());
            unsatisfied.initCause(e);
            throw unsatisfied;
        }
    }

    /** Quarkus removes the beans nothing injects when the application is built, and a phase parameter is a lookup. */
    private String removedBeanHint() {
        return beanManager.getClass().getName().startsWith("io.quarkus.")
                ? ". On Quarkus, a bean that nothing injects is removed when the application is built: when the"
                        + " parameter is an interface, annotate the bean with @Unremovable or give it a bean name"
                : "";
    }
}
