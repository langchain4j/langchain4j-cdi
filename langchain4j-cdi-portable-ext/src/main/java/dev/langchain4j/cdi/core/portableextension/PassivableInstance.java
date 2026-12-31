package dev.langchain4j.cdi.core.portableextension;

import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.CDI;
import java.io.Serializable;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Handler of the proxy that stands for an agent, an AI service or a decision service in a passivating scope, such as a
 * session. What LangChain4j creates is not serializable, and a server drops a whole session when it cannot write one of
 * its objects: only a reference is written, and the object stays in memory until its bean instance is destroyed.
 *
 * <p>Where the object is not in memory, after a restart or on another server, a new one is created: it has none of the
 * state of the former.
 */
final class PassivableInstance implements InvocationHandler, Serializable {

    private static final long serialVersionUID = 1L;

    /** The objects of the instances that are not destroyed, by the key of their reference. */
    static final Map<String, Target> LIVE = new ConcurrentHashMap<>();

    /**
     * The references in memory, each under itself. All the copies of a reference share its target, its lock and the
     * fact that it was destroyed, which is remembered as long as one of them can still be called.
     */
    static final Map<PassivableInstance, WeakReference<PassivableInstance>> REFERENCES = new WeakHashMap<>();

    private final String beanId;
    private final String key = UUID.randomUUID().toString();

    /** Kept here too, so that a call made after the destruction does not register an object nothing would release. */
    private transient volatile Target target;

    private transient boolean destroyed;

    /**
     * What the proxy calls.
     *
     * @param instance the object, behind its interceptors if it has some
     * @param raw what LangChain4j created, the same object without interceptors
     * @param context holds the dependent objects created with the object, such as those of its interceptors
     */
    record Target(Object instance, Object raw, CreationalContext<?> context) {}

    /** A bean whose instances can be created again where they are activated. */
    interface Source {

        /** @return a new object for an instance that was passivated */
        Target createTarget();
    }

    private PassivableInstance(String beanId, Target target) {
        this.beanId = beanId;
        this.target = target;
        LIVE.put(key, target);
    }

    /**
     * Creates an object with a context of its own, which is released if the creation fails: there is then no target
     * whose destruction would do it.
     */
    static <T> Target createTarget(CreationalContext<T> context, Function<CreationalContext<T>, Target> creator) {
        boolean created = false;
        try {
            Target target = creator.apply(context);
            created = true;
            return target;
        } finally {
            if (!created) {
                context.release();
            }
        }
    }

    /** @return a serializable proxy with all the interfaces of the object */
    static <T> T proxy(Class<T> beanInterface, String beanId, Target target) {
        Set<Class<?>> interfaces = new LinkedHashSet<>();
        for (Class<?> type = target.raw().getClass(); type != null; type = type.getSuperclass()) {
            Collections.addAll(interfaces, type.getInterfaces());
        }
        return beanInterface.cast(Proxy.newProxyInstance(
                beanInterface.getClassLoader(),
                interfaces.toArray(Class<?>[]::new),
                shared(new PassivableInstance(beanId, target))));
    }

    /**
     * Forgets the object of a destroyed instance, and releases the dependent objects created with it.
     *
     * @param instance the instance the container destroys
     * @param destroyer is given the object without its interceptors, unless it was not used since the server was
     *     restarted
     */
    static void destroy(Object instance, Consumer<Object> destroyer) {
        Target released = ((PassivableInstance) Proxy.getInvocationHandler(instance)).markDestroyed();
        if (released == null) {
            return;
        }
        try {
            destroyer.accept(released.raw());
        } finally {
            released.context().release();
        }
    }

    static boolean isProxy(Object instance) {
        return Proxy.isProxyClass(instance.getClass())
                && Proxy.getInvocationHandler(instance) instanceof PassivableInstance;
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        Target current = target();
        // the interceptors are applied by an object that only has the methods of the bean interface
        Object receiver =
                method.getDeclaringClass().isInstance(current.instance()) ? current.instance() : current.raw();
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private Target target() {
        Target current = target;
        return current != null ? current : activate();
    }

    /**
     * Creating the object can activate the sub-agents of an agent, which are other references: it is not done inside an
     * operation of {@link #LIVE}, which does not support a nested one.
     */
    private synchronized Target activate() {
        if (target == null) {
            if (destroyed) {
                throw new IllegalStateException("This instance of " + beanId + " was destroyed");
            }
            Target live = LIVE.get(key);
            if (live == null) {
                live = createAgain();
                LIVE.put(key, live);
            }
            target = live;
        }
        return target;
    }

    private synchronized Target markDestroyed() {
        destroyed = true;
        return LIVE.remove(key);
    }

    /** Copies of a reference, read several times from the same session, are replaced by a single one. */
    private Object readResolve() {
        return shared(this);
    }

    private static PassivableInstance shared(PassivableInstance reference) {
        synchronized (REFERENCES) {
            WeakReference<PassivableInstance> known = REFERENCES.get(reference);
            PassivableInstance shared = known == null ? null : known.get();
            if (shared == null) {
                REFERENCES.put(reference, new WeakReference<>(reference));
                shared = reference;
            }
            return shared;
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PassivableInstance reference && key.equals(reference.key);
    }

    @Override
    public int hashCode() {
        return key.hashCode();
    }

    private Target createAgain() {
        if (CDI.current().getBeanManager().getPassivationCapableBean(beanId) instanceof Source source) {
            return source.createTarget();
        }
        throw new IllegalStateException(beanId + " of a passivated context is no longer a bean");
    }
}
