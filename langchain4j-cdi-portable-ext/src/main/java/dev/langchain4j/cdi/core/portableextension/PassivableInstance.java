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
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Handler of the proxy that stands for an agent, an AI service or a decision service in a passivating scope, such as a
 * session. What LangChain4j creates is not serializable, and a server drops a whole session when it cannot write one of
 * its objects: only a reference is written, and the object stays in memory until its bean instance is destroyed.
 *
 * <p>Where the object is not in memory, after a restart or on another server, a new one is created: it has none of the
 * state of the former. The reference counts these creations, so that a session coming back to a server it had left does
 * not find there the object of that time, which is destroyed.
 */
final class PassivableInstance implements InvocationHandler, Serializable {

    private static final long serialVersionUID = 1L;

    private static final Logger LOGGER = Logger.getLogger(PassivableInstance.class.getName());

    /** The objects of the instances that are not destroyed, by the key of their reference. */
    static final Map<String, Live> LIVE = new ConcurrentHashMap<>();

    /**
     * The references in memory, each under itself. All the copies of a reference share its target, its lock and the
     * fact that it was destroyed, which is remembered as long as one of them can still be called.
     */
    static final Map<PassivableInstance, WeakReference<PassivableInstance>> REFERENCES = new WeakHashMap<>();

    private final String beanId;
    private final String key = UUID.randomUUID().toString();

    /** Kept here too, so that a call made after the destruction does not register an object nothing would release. */
    private transient volatile Live live;

    /** The version of the object the session was last used with, on any server. */
    private volatile Version version = new Version(1, UUID.randomUUID().toString());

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

        /** Destroys such an object, and releases the dependent objects created with it. */
        void destroyTarget(Target target);
    }

    /**
     * The version of the object of an instance.
     *
     * @param number how many times it was created
     * @param id tells apart the objects that two servers created from the same session
     */
    private record Version(int number, String id) implements Serializable {

        Version next() {
            return new Version(number + 1, UUID.randomUUID().toString());
        }

        /** The other one can be more recent: a server may read again a session it wrote a while ago. */
        boolean replaces(Version other) {
            return number > other.number || number == other.number && !id.equals(other.id);
        }
    }

    /** An object in memory. */
    record Live(Target target, Version version) {}

    private PassivableInstance(String beanId, Target target) {
        this.beanId = beanId;
        this.live = new Live(target, version);
        LIVE.put(key, live);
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
     * Destroys the object of an instance, unless it was not used since the server was restarted.
     *
     * @param instance the instance the container destroys
     * @param source its bean
     */
    static void destroy(Object instance, Source source) {
        Live released = ((PassivableInstance) Proxy.getInvocationHandler(instance)).markDestroyed();
        if (released != null) {
            source.destroyTarget(released.target());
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
        // the bean interface may not be public
        method.trySetAccessible();
        try {
            return method.invoke(receiver, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }

    private Target target() {
        Live current = live;
        return (current != null ? current : activate()).target();
    }

    /**
     * Creating the object can activate the sub-agents of an agent, which are other references: it is not done inside an
     * operation of {@link #LIVE}, which does not support a nested one.
     */
    private synchronized Live activate() {
        if (live == null) {
            if (destroyed) {
                throw new IllegalStateException("This instance of " + beanId + " was destroyed");
            }
            Live current = LIVE.get(key);
            if (current != null && version.replaces(current.version())) {
                LIVE.remove(key);
                destroyFormer(current);
                current = null;
            }
            if (current == null) {
                current = new Live(source().createTarget(), version.next());
                LIVE.put(key, current);
            }
            version = current.version();
            live = current;
        }
        return live;
    }

    /** The session was used on another server since: a failure must not keep it from being used here. */
    private void destroyFormer(Live former) {
        try {
            source().destroyTarget(former.target());
        } catch (RuntimeException e) {
            LOGGER.log(Level.WARNING, "Failed to destroy the former object of " + beanId, e);
        }
    }

    private synchronized Live markDestroyed() {
        destroyed = true;
        return LIVE.remove(key);
    }

    /** Copies of a reference, read several times from the same session, are replaced by a single one. */
    private Object readResolve() {
        PassivableInstance shared = shared(this);
        if (shared != this) {
            shared.update(version);
        }
        return shared;
    }

    /** Takes the version of a copy that was just read, which is more recent if it comes from another server. */
    private synchronized void update(Version read) {
        if (read.replaces(version)) {
            version = read;
            live = null;
        }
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

    private Source source() {
        if (CDI.current().getBeanManager().getPassivationCapableBean(beanId) instanceof Source source) {
            return source;
        }
        throw new IllegalStateException(beanId + " of a passivated context is no longer a bean");
    }
}
