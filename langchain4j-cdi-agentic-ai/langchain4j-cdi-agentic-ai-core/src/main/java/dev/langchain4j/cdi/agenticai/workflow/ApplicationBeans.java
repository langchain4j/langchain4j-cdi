package dev.langchain4j.cdi.agenticai.workflow;

import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The container of the application, as the calling thread sees it.
 *
 * <p>On Payara (measured on Payara 6; GlassFish has the same integration of Weld and was not tested) the
 * {@code BeanManager} and the {@code Instance} an extension is given belong to the archive of the extension, and do not
 * see the beans of {@code WEB-INF/classes}; {@code CDI.current()} does. What the engine looks up for the application
 * (the parameters of the workflow methods, the tools and the other beans of the model, the validator) is therefore
 * asked here first, and from what the extension was given when there is no container on the thread or when it does not
 * have the bean.
 *
 * <p>This class must stay in a jar that is not a bean archive, and the call must stay in this class. Payara chooses the
 * archive from the class that calls {@code CDI.current()}, and gives the root of the application only to a class that
 * no bean archive holds: with a {@code beans.xml} or a bean class in this jar, or with the same call made from the jar
 * of an extension, the manager of that jar would come back.
 *
 * <p>What the thread is given wins over what the engine was given. A JVM that runs several containers at once (Weld SE
 * can) may give a thread another container than the one of the engine: such a setup is not supported.
 */
public final class ApplicationBeans {

    private static final Logger LOGGER = Logger.getLogger(ApplicationBeans.class.getName());

    private ApplicationBeans() {}

    /** @return the container of the application, {@code null} when the calling thread has none */
    public static CDI<Object> container() {
        try {
            return CDI.current();
        } catch (RuntimeException | LinkageError e) {
            // No container, or none that can be told from the others, on this thread
            LOGGER.log(Level.FINE, "No container of the application on thread {0}: {1}", new Object[] {
                Thread.currentThread().getName(), e.toString()
            });
            return null;
        }
    }

    /** @return the manager of the application, {@code null} when the calling thread has none */
    public static BeanManager manager() {
        CDI<Object> container = container();
        if (container == null) {
            return null;
        }
        try {
            return container.getBeanManager();
        } catch (RuntimeException | LinkageError e) {
            LOGGER.log(Level.FINE, "No manager of the application on thread {0}: {1}", new Object[] {
                Thread.currentThread().getName(), e.toString()
            });
            return null;
        }
    }
}
