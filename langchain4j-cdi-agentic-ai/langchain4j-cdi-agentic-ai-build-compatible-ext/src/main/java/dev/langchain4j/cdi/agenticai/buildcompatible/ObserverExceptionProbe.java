package dev.langchain4j.cdi.agenticai.buildcompatible;

import jakarta.enterprise.event.ObserverException;
import jakarta.enterprise.inject.build.compatible.spi.Parameters;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticObserver;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.EventContext;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Finds out what the container does with the exception of an observer registered by a build-compatible extension: some
 * throw it as it is to the code that fired the event (ArC), some wrap it in an {@code ObserverException} first (Weld).
 * The specification of Jakarta Agentic AI wants one {@code ObserverException} around the exception of the phase, so the
 * observer of a trigger has to know.
 *
 * <p>The extension registers an observer that always fails, for an event only this class fires.
 */
public final class ObserverExceptionProbe {

    private static final Logger LOGGER = Logger.getLogger(ObserverExceptionProbe.class.getName());

    private ObserverExceptionProbe() {}

    /**
     * Fires the event of the probe and looks at what comes back.
     *
     * @param beanManager the container
     * @return whether the container wraps what such an observer throws in an {@code ObserverException}
     */
    static boolean containerWraps(BeanManager beanManager) {
        try {
            beanManager.getEvent().select(Probe.class).fire(new Probe());
        } catch (ProbeException e) {
            return false;
        } catch (ObserverException e) {
            if (e.getCause() instanceof ProbeException) {
                return true;
            }
            // An observer of the application took the event of the probe and failed
            LOGGER.log(Level.FINE, "The probe of observer exceptions came back as something else", e);
            return false;
        } catch (RuntimeException e) {
            LOGGER.log(Level.FINE, "The probe of observer exceptions came back as something else", e);
            return false;
        }
        LOGGER.fine("The probe of observer exceptions was not observed");
        return false;
    }

    /** The event of the probe. */
    public static final class Probe {
        Probe() {}
    }

    /** What the observer of the probe throws. */
    static final class ProbeException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        ProbeException() {
            super("The probe of observer exceptions", null, false, false);
        }
    }

    /** The observer of the probe: it fails. */
    public static class Observer implements SyntheticObserver<Probe> {

        /** Creates a new instance. */
        public Observer() {}

        @Override
        public void observe(EventContext<Probe> event, Parameters params) {
            throw new ProbeException();
        }
    }
}
