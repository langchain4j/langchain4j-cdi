package dev.langchain4j.cdi.core.portableextension;

import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.Default;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.InjectionPoint;
import jakarta.enterprise.inject.spi.InterceptionFactory;
import jakarta.enterprise.inject.spi.PassivationCapable;
import java.lang.annotation.Annotation;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * What the beans of the interfaces that LangChain4j implements have in common: their interceptors, their passivation
 * and the release of what was created with them.
 *
 * @param <T> the interface
 */
abstract class LangChain4JBean<T>
        implements Bean<T>, InterceptorBeanAttributes<T>, PassivationCapable, PassivableInstance.Source {

    private final Class<T> beanInterface;
    private final Class<? extends Annotation> scope;
    private final BeanManager beanManager;
    private Set<Annotation> interceptorBindings;

    /**
     * What LangChain4j created, by the proxy applying its interceptors, which has the methods of the bean interface
     * only.
     */
    private final Map<Object, Object> intercepted = Collections.synchronizedMap(new IdentityHashMap<>());

    LangChain4JBean(Class<T> beanInterface, Class<? extends Annotation> scope, BeanManager beanManager) {
        this.beanInterface = beanInterface;
        this.scope = scope;
        this.beanManager = beanManager;
    }

    /** @return a new implementation of the interface, without interceptors */
    abstract T createRaw();

    /**
     * Destroys what {@link #createRaw} created. Nothing by default: its dependencies are beans, which the container
     * destroys with their own scope.
     */
    void destroyRaw(Object raw) {}

    @Override
    public T create(CreationalContext<T> creationalContext) {
        if (beanManager.isPassivatingScope(scope)) {
            // the context given here is passivated with the session: the dependent objects stay with the target
            return PassivableInstance.proxy(beanInterface, getId(), createTarget());
        }
        PassivableInstance.Target target = createTarget(creationalContext);
        // a dependent instance may never be destroyed, and has nothing that needs it
        if (target.instance() != target.raw() && scope != Dependent.class) {
            intercepted.put(target.instance(), target.raw());
        }
        return beanInterface.cast(target.instance());
    }

    /** The context is released if the creation fails: there is then no target whose destruction would do it. */
    @Override
    public PassivableInstance.Target createTarget() {
        CreationalContext<T> context = beanManager.createCreationalContext(this);
        boolean created = false;
        try {
            PassivableInstance.Target target = createTarget(context);
            created = true;
            return target;
        } finally {
            if (!created) {
                context.release();
            }
        }
    }

    private PassivableInstance.Target createTarget(CreationalContext<T> context) {
        T raw = createRaw();
        if (getInterceptorBindings().isEmpty()) {
            return new PassivableInstance.Target(raw, raw, context);
        }
        InterceptionFactory<T> factory = beanManager.createInterceptionFactory(context, beanInterface);
        getInterceptorBindings().forEach(factory.configure()::add);
        return new PassivableInstance.Target(factory.createInterceptedInstance(raw), raw, context);
    }

    @Override
    public void destroyTarget(PassivableInstance.Target target) {
        try {
            destroyRaw(target.raw());
        } finally {
            target.context().release();
        }
    }

    @Override
    public void destroy(T instance, CreationalContext<T> creationalContext) {
        try {
            if (PassivableInstance.isProxy(instance)) {
                PassivableInstance.destroy(instance, this);
            } else {
                Object raw = intercepted.remove(instance);
                destroyRaw(raw != null ? raw : instance);
            }
        } finally {
            creationalContext.release();
        }
    }

    @Override
    public String getId() {
        return beanInterface.getName();
    }

    @Override
    public Class<?> getBeanClass() {
        return beanInterface;
    }

    @Override
    public Class<? extends Annotation> getScope() {
        return scope;
    }

    @Override
    public Set<Type> getTypes() {
        return Collections.singleton(beanInterface);
    }

    @Override
    public Set<Annotation> getQualifiers() {
        return Set.of(Default.Literal.INSTANCE, Any.Literal.INSTANCE);
    }

    @Override
    public boolean isAlternative() {
        return false;
    }

    @Override
    public Set<InjectionPoint> getInjectionPoints() {
        return Collections.emptySet();
    }

    @Override
    public Set<Annotation> getInterceptorBindings() {
        if (interceptorBindings == null) interceptorBindings = new HashSet<>();
        return interceptorBindings;
    }
}
