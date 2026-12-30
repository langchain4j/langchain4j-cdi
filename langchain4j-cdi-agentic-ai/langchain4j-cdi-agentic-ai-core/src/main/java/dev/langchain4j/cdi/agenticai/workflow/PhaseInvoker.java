package dev.langchain4j.cdi.agenticai.workflow;

import dev.langchain4j.cdi.agenticai.metadata.PhaseMethod;
import jakarta.enterprise.context.spi.Context;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Invokes a workflow method on the agent.
 *
 * <p>The method is invoked on the contextual instance of the agent, taken from the context of its scope, and not on a
 * client proxy: that instance is the one the container built with the interceptors of the agent, so they apply to the
 * phase, and it is the object the fields of the agent belong to, so methods that are not public work too.
 */
final class PhaseInvoker {

    private static final String VALIDATOR_CLASS = "jakarta.validation.Validator";

    private final BeanManager beanManager;
    private final ParameterResolver parameters;
    private volatile boolean validationLookedUp;
    private volatile ParameterValidation validation;

    PhaseInvoker(BeanManager beanManager) {
        this.beanManager = beanManager;
        this.parameters = new ParameterResolver(beanManager);
    }

    /**
     * @param phase the method to invoke
     * @param bean the bean of the agent
     * @param run the run in progress
     * @param exception the exception being handled, {@code null} outside an exception handler
     * @return what the method returned, {@code null} for a {@code void} method
     * @throws PhaseNotInvokedException when the method could not be invoked: an argument cannot be resolved, or the
     *     method is not accessible
     * @throws Throwable what the method threw, as it threw it, or the {@code ConstraintViolationException} of an
     *     argument that is not valid
     */
    Object invoke(PhaseMethod phase, Bean<?> bean, DefaultWorkflowRun run, Throwable exception) throws Throwable {
        Method method = phase.method();
        Object agent = contextualInstance(bean);
        Object target = Modifier.isStatic(method.getModifiers()) ? null : agent;
        CreationalContext<?> dependents = beanManager.createCreationalContext(null);
        try {
            Object[] arguments;
            try {
                arguments = parameters.resolve(phase, bean, run, exception, dependents);
                makeAccessible(method, target);
            } catch (RuntimeException e) {
                throw new PhaseNotInvokedException(e);
            }
            ParameterValidation validation = validation();
            if (validation != null && arguments.length > 0) {
                validation.validate(agent, method, arguments);
            }
            try {
                return method.invoke(target, arguments);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            } catch (IllegalArgumentException | IllegalAccessException e) {
                // Thrown by the reflective call itself, not by the method: an argument of the wrong type
                throw new PhaseNotInvokedException(e);
            }
        } finally {
            dependents.release();
        }
    }

    /** @return the instance of the agent in the context of its scope, created if the context does not hold one yet */
    @SuppressWarnings({"unchecked", "rawtypes"})
    Object contextualInstance(Bean<?> bean) {
        Context context = beanManager.getContext(bean.getScope());
        Object existing = context.get(bean);
        return existing != null ? existing : context.get((Bean) bean, beanManager.createCreationalContext(bean));
    }

    /** Releases what the validation of the parameters holds. The invoker is not to be used afterwards. */
    void close() {
        ParameterValidation current = validation;
        if (current != null) {
            current.close();
        }
    }

    private static void makeAccessible(Method method, Object target) {
        if (!method.canAccess(target) && !method.trySetAccessible()) {
            throw new IllegalStateException(method + " cannot be invoked: it is not public and its package is not open"
                    + " to the Jakarta Agentic AI runtime. Make the method and its class public, or open the"
                    + " package");
        }
    }

    private ParameterValidation validation() {
        if (!validationLookedUp) {
            synchronized (this) {
                if (!validationLookedUp) {
                    validation = validationApiPresent() ? ParameterValidation.create(beanManager) : null;
                    validationLookedUp = true;
                }
            }
        }
        return validation;
    }

    private static boolean validationApiPresent() {
        try {
            Class.forName(VALIDATOR_CLASS, false, PhaseInvoker.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
