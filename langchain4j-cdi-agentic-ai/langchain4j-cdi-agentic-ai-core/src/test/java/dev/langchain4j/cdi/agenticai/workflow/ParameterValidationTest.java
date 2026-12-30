package dev.langchain4j.cdi.agenticai.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.AmbiguousResolutionException;
import jakarta.enterprise.inject.Produces;
import jakarta.enterprise.inject.se.SeContainer;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.executable.ExecutableValidator;
import jakarta.validation.metadata.BeanDescriptor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.jboss.weld.environment.se.Weld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The validation of the parameters when the {@code Validator} bean of the application depends on the thread, as the one
 * of Open Liberty does: it fails on the threads that do not have the context of the application.
 */
class ParameterValidationTest {

    /** What the validator of the application does when it is asked for what validates methods. */
    enum Mood {
        WORKS,
        NO_CONTEXT,
        REFUSES
    }

    static volatile Mood mood;
    static final AtomicInteger ASKED = new AtomicInteger();
    static ValidatorFactory realFactory;

    /** Gives the application a validator that needs the context of the application on the thread. */
    @ApplicationScoped
    static class Validators {
        @Produces
        @ApplicationScoped
        Validator validator() {
            Validator real = realFactory.getValidator();
            return new Validator() {
                @Override
                public ExecutableValidator forExecutables() {
                    ASKED.incrementAndGet();
                    return switch (mood) {
                        case WORKS -> real.forExecutables();
                        case NO_CONTEXT -> throw new NullPointerException("no component on this thread");
                        case REFUSES -> throw new ValidationException("not configured");
                    };
                }

                @Override
                public <T> Set<ConstraintViolation<T>> validate(T object, Class<?>... groups) {
                    return real.validate(object, groups);
                }

                @Override
                public <T> Set<ConstraintViolation<T>> validateProperty(
                        T object, String propertyName, Class<?>... groups) {
                    return real.validateProperty(object, propertyName, groups);
                }

                @Override
                public <T> Set<ConstraintViolation<T>> validateValue(
                        Class<T> beanType, String propertyName, Object value, Class<?>... groups) {
                    return real.validateValue(beanType, propertyName, value, groups);
                }

                @Override
                public BeanDescriptor getConstraintsForClass(Class<?> type) {
                    return real.getConstraintsForClass(type);
                }

                @Override
                public <T> T unwrap(Class<T> type) {
                    return real.unwrap(type);
                }
            };
        }
    }

    public static class Desk {
        public void greet(@NotBlank String name) {}
    }

    private static final Logger LOGGER = Logger.getLogger(ParameterValidation.class.getName());

    private final List<LogRecord> warned = new CopyOnWriteArrayList<>();
    private final Handler warnings = new Handler() {
        @Override
        public void publish(LogRecord record) {
            if (record.getLevel().intValue() >= Level.WARNING.intValue()) {
                warned.add(record);
            }
        }

        @Override
        public void flush() {}

        @Override
        public void close() {}
    };

    private SeContainer container;
    private ParameterValidation validation;
    private final Desk desk = new Desk();
    private Method greet;

    @BeforeEach
    void startContainer() throws NoSuchMethodException {
        realFactory = Validation.buildDefaultValidatorFactory();
        ASKED.set(0);
        mood = Mood.WORKS;
        container =
                new Weld().disableDiscovery().addBeanClasses(Validators.class).initialize();
        validation = ParameterValidation.create(container.getBeanManager());
        warned.clear();
        LOGGER.addHandler(warnings);
        greet = Desk.class.getMethod("greet", String.class);
    }

    @AfterEach
    void stopContainer() {
        LOGGER.removeHandler(warnings);
        if (validation != null) {
            validation.close();
        }
        if (container.isRunning()) {
            container.close();
        }
        realFactory.close();
    }

    private void greet(String name) {
        validation.validate(desk, greet, new Object[] {name});
    }

    @Test
    void theValidatorOfTheApplicationValidates() {
        assertThatCode(() -> greet("Ada")).doesNotThrowAnyException();
        assertThatThrownBy(() -> greet(" ")).isInstanceOf(ConstraintViolationException.class);
    }

    @Test
    void whenTheValidatorOfTheApplicationHasNoContextAnotherOneValidates() {
        mood = Mood.NO_CONTEXT;

        assertThatCode(() -> greet("Ada")).doesNotThrowAnyException();
        assertThatThrownBy(() -> greet(" ")).isInstanceOf(ConstraintViolationException.class);
    }

    @Test
    void theValidatorOfTheApplicationIsUsedAsSoonAsItWorks() {
        mood = Mood.NO_CONTEXT;
        greet("Ada");
        greet("Ada");
        // It is asked again each time, until it answers, and the application is told once
        assertThat(ASKED).hasValue(2);
        assertThat(warned).hasSize(1);
        assertThat(warned.get(0).getMessage()).contains("cannot be used on thread");

        mood = Mood.WORKS;
        greet("Ada");
        assertThat(ASKED).hasValue(3);
    }

    // The validator of this test fails whatever the thread: what another thread adds is that the warning is for all
    @Test
    void theWarningIsLoggedOnceForAllTheThreads() throws Exception {
        mood = Mood.NO_CONTEXT;
        ExecutorService other = Executors.newSingleThreadExecutor();
        try {
            assertThat(other.submit(() -> catchThrowable(() -> greet(" "))).get(30, TimeUnit.SECONDS))
                    .isInstanceOf(ConstraintViolationException.class);
        } finally {
            other.shutdownNow();
        }
        assertThatThrownBy(() -> greet(" ")).isInstanceOf(ConstraintViolationException.class);
        assertThat(warned).hasSize(1);
    }

    @Test
    void whatTheValidatorOfTheApplicationGaveLastValidatesWhereItFails() {
        greet("Ada");
        assertThat(ASKED).hasValue(1);

        // It is asked for each call, and what it gave before serves when it fails: no other validator is needed
        mood = Mood.NO_CONTEXT;
        assertThatThrownBy(() -> greet(" ")).isInstanceOf(ConstraintViolationException.class);
        assertThat(ASKED).hasValue(2);
        assertThat(warned).isEmpty();
    }

    @Test
    void withoutAValidatorBeanTheDefaultConfigurationValidates() {
        // The only container of the thread: with two of them the validator of the other one would be found
        validation.close();
        validation = null;
        container.close();
        try (SeContainer plain = new Weld("no-validator")
                .disableDiscovery()
                .addBeanClasses(Desk.class)
                .initialize()) {
            ParameterValidation withoutBean = ParameterValidation.create(plain.getBeanManager());
            try {
                withoutBean.validate(desk, greet, new Object[] {"Ada"});
                assertThatThrownBy(() -> withoutBean.validate(desk, greet, new Object[] {" "}))
                        .isInstanceOf(ConstraintViolationException.class);
            } finally {
                withoutBean.close();
            }
        }
        assertThat(ASKED).hasValue(0);
        assertThat(warned).isEmpty();
    }

    /** A second validator: the application then has two. */
    @ApplicationScoped
    static class MoreValidators {
        @Produces
        @ApplicationScoped
        Validator another() {
            return realFactory.getValidator();
        }
    }

    @Test
    void aValidatorBeanThatCannotBeTakenIsNotWorkedAround() {
        try (SeContainer two = new Weld("two-validators")
                .disableDiscovery()
                .addBeanClasses(Validators.class, MoreValidators.class)
                .initialize()) {
            ParameterValidation ambiguous = ParameterValidation.create(two.getBeanManager());
            try {
                // Twice: it is looked up again, and never replaced by the default configuration
                for (int call = 0; call < 2; call++) {
                    assertThatThrownBy(() -> ambiguous.validate(desk, greet, new Object[] {"Ada"}))
                            .isInstanceOf(IllegalStateException.class)
                            .hasMessageContaining("cannot be taken")
                            .hasCauseInstanceOf(AmbiguousResolutionException.class);
                }
            } finally {
                ambiguous.close();
            }
        }
        assertThat(warned).isEmpty();
    }

    @Test
    void aClosedValidationRefusesTheCall() {
        greet("Ada");
        validation.close();

        assertThatThrownBy(() -> greet("Ada"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("closed");
    }

    @Test
    void aRefusalOfTheValidatorIsNotWorkedAround() {
        mood = Mood.REFUSES;

        assertThatThrownBy(() -> greet("Ada"))
                .isInstanceOf(ValidationException.class)
                .hasMessage("not configured");
    }
}
