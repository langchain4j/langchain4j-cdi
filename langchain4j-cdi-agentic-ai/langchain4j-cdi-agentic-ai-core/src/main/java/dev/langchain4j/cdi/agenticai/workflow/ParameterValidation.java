package dev.langchain4j.cdi.agenticai.workflow;

import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.executable.ExecutableValidator;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Validates the arguments of the workflow methods with Jakarta Validation.
 *
 * <p>The {@link Validator} bean of the application validates, and is asked for each call: a server may give the
 * validator of the module that calls. Such a bean may find it through the context of the calling thread, and fail on a
 * thread that has none: the thread of an asynchronous observer, on Open Liberty. There the {@link ExecutableValidator}
 * the bean gave last validates, and before it gave any a validator of our own, with the default configuration of
 * Jakarta Validation. Only a validator that fails when it is asked is worked around: a {@code Validator} bean that
 * cannot be taken (two of them, a producer that fails) fails the call. An application without a {@code Validator} bean
 * (plain CDI SE) gets the provider on the class path, and nothing is validated when there is none.
 *
 * <p>This class is the only one that refers to the Jakarta Validation API, and is loaded only when that API is there:
 * see {@link PhaseInvoker}.
 */
final class ParameterValidation {

    private static final Logger LOGGER = Logger.getLogger(ParameterValidation.class.getName());

    private final BeanManager beanManager;

    /** The {@code Validator} bean, once it could be taken. */
    private volatile Validator bean;

    private CreationalContext<?> beanContext;

    /** The application has no {@code Validator} bean. */
    private volatile boolean noBean;

    /** What the bean gave last to validate methods with: it does not depend on the thread. */
    private volatile ExecutableValidator lastGiven;

    /** Our own validator: without a bean, or on the threads the bean does not work on. */
    private ValidatorFactory ownFactory;

    private ExecutableValidator own;
    private boolean ownFailed;
    private boolean warned;

    /** Neither a bean nor a provider: nothing validates. */
    private volatile boolean off;

    private volatile boolean closed;

    private ParameterValidation(BeanManager beanManager) {
        this.beanManager = beanManager;
    }

    /**
     * Prepares the validation. Nothing is looked up before the first call is validated, and a lookup that fails is made
     * again with the next call: it never turns the validation off.
     *
     * @param beanManager gives the {@link Validator} bean of the application
     * @return the validation to apply
     */
    static ParameterValidation create(BeanManager beanManager) {
        return new ParameterValidation(beanManager);
    }

    /** Closes the validator factory this validation created, and releases the validator bean it took. */
    synchronized void close() {
        closed = true;
        if (beanContext != null) {
            try {
                beanContext.release();
            } catch (RuntimeException e) {
                LOGGER.log(Level.FINE, "The validator of the workflow methods could not be released", e);
            }
        }
        if (ownFactory != null) {
            try {
                ownFactory.close();
            } catch (RuntimeException e) {
                LOGGER.log(Level.FINE, "The validator factory of the workflow methods could not be closed", e);
            }
        }
        bean = null;
        beanContext = null;
        lastGiven = null;
        ownFactory = null;
        own = null;
    }

    /**
     * Validates the arguments of a call.
     *
     * @throws ConstraintViolationException when an argument violates a constraint of its parameter
     * @throws IllegalStateException when the application has a validator and it cannot be taken, or nothing can
     *     validate on this thread, or when this validation is closed
     */
    void validate(Object instance, Method method, Object[] arguments) {
        ExecutableValidator executables = executables();
        if (executables == null) {
            return;
        }
        Set<ConstraintViolation<Object>> violations = executables.validateParameters(instance, method, arguments);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
    }

    /** @return what validates this call, {@code null} when the application has no Jakarta Validation provider */
    private ExecutableValidator executables() {
        if (closed) {
            throw new IllegalStateException("The workflow engine is closed: its methods are not validated any more");
        }
        if (off) {
            return null;
        }
        if (noBean) {
            return own(null);
        }
        // A bean that cannot be taken is not a matter of thread: that is not worked around
        Validator validator = bean();
        if (validator == null) {
            return own(null);
        }
        try {
            ExecutableValidator given = validator.forExecutables();
            lastGiven = given;
            return given;
        } catch (ValidationException e) {
            // The validator answered: what it refuses is not worked around
            throw e;
        } catch (RuntimeException e) {
            ExecutableValidator kept = lastGiven;
            if (kept == null) {
                return own(e);
            }
            LOGGER.log(
                    Level.FINE,
                    "The Validator bean of the application cannot be used on thread {0} ({1}): what it gave last"
                            + " validates",
                    new Object[] {Thread.currentThread().getName(), e.toString()});
            return kept;
        }
    }

    /**
     * @return the {@code Validator} bean, {@code null} when the application has none
     * @throws IllegalStateException when the application has such a bean and it cannot be taken
     */
    private Validator bean() {
        Validator taken = bean;
        if (taken != null) {
            return taken;
        }
        synchronized (this) {
            if (bean != null || noBean || closed) {
                return bean;
            }
            BeanManager manager = beanManager;
            Set<Bean<?>> beans = manager.getBeans(Validator.class);
            if (beans.isEmpty()) {
                // The manager of an extension does not see every bean on some servers
                BeanManager application = ApplicationBeans.manager();
                if (application != null) {
                    manager = application;
                    beans = manager.getBeans(Validator.class);
                }
            }
            if (beans.isEmpty()) {
                noBean = true;
                LOGGER.fine("The application has no Validator bean: the parameters of the workflow methods are"
                        + " validated with the default configuration of Jakarta Validation");
                return null;
            }
            CreationalContext<?> context = null;
            try {
                Bean<?> resolved = manager.resolve(beans);
                context = manager.createCreationalContext(resolved);
                bean = (Validator) manager.getReference(resolved, Validator.class, context);
                beanContext = context;
            } catch (RuntimeException e) {
                if (context != null) {
                    context.release();
                }
                throw new IllegalStateException(
                        "The Validator bean of the application cannot be taken, so the parameters of the workflow"
                                + " methods cannot be validated: " + e,
                        e);
            }
            return bean;
        }
    }

    /**
     * @param failure why the {@code Validator} bean cannot validate this call, {@code null} when the application has no
     *     such bean
     */
    private synchronized ExecutableValidator own(RuntimeException failure) {
        if (closed) {
            throw new IllegalStateException("The workflow engine is closed: its methods are not validated any more");
        }
        if (own == null && !ownFailed) {
            try {
                ownFactory = Validation.buildDefaultValidatorFactory();
                own = ownFactory.getValidator().forExecutables();
            } catch (RuntimeException | LinkageError e) {
                ownFailed = true;
                if (failure == null) {
                    off = true;
                    LOGGER.log(
                            Level.INFO,
                            "No Jakarta Validation provider is available: the parameters of the workflow methods"
                                    + " are not validated ({0})",
                            e.toString());
                } else {
                    failure.addSuppressed(e);
                }
            }
        }
        if (failure == null) {
            return own;
        }
        if (own == null) {
            // The application validates: a call that cannot be validated does not go through
            throw new IllegalStateException(
                    "The parameters of the workflow methods cannot be validated on thread "
                            + Thread.currentThread().getName() + ": the Validator bean of the application failed ("
                            + failure + ") and no other Jakarta Validation provider can be created. A server may"
                            + " need the context of the application on the thread: fire an asynchronous event with"
                            + " an executor of the server, NotificationOptions.ofExecutor(managedExecutor)",
                    failure);
        }
        if (warned) {
            LOGGER.log(
                    Level.FINE,
                    "The Validator bean of the application cannot be used on thread {0} ({1}): the default"
                            + " configuration of Jakarta Validation validates",
                    new Object[] {Thread.currentThread().getName(), failure.toString()});
        } else {
            warned = true;
            LOGGER.log(
                    Level.WARNING,
                    "The Validator bean of the application cannot be used on thread {0} ({1}): until it can, the"
                            + " parameters of the workflow methods are validated with the default configuration of"
                            + " Jakarta Validation, without what the application configures",
                    new Object[] {Thread.currentThread().getName(), failure.toString()});
        }
        return own;
    }
}
