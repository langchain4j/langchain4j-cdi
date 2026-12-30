package dev.langchain4j.cdi.agenticai.llm;

import dev.langchain4j.cdi.agenticai.workflow.ApplicationBeans;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.util.TypeLiteral;
import java.lang.annotation.Annotation;
import java.util.Iterator;
import java.util.function.Supplier;

/**
 * A lookup that asks the container of the application first, and the lookup an extension was given for what the
 * application does not have.
 *
 * <p>On Payara the lookup of a bean that an extension adds belongs to the archive of that extension, and does not see
 * the beans of {@code WEB-INF/classes}: a tool, a guardrail or a chat model of the application is not found there, and
 * a tool named by its class is then created with {@code new}, without its injected fields. See
 * {@link ApplicationBeans}.
 *
 * <p>One of the two lookups answers, the beans of both are never put together: the one of the application when it has a
 * bean, the other one otherwise.
 *
 * @param <T> the type of the beans
 */
final class ApplicationLookup<T> implements Instance<T> {

    private final Supplier<? extends Instance<T>> application;
    private final Instance<T> given;

    /**
     * @param application gives the lookup of the application, asked first; it gives {@code null} on a thread that has
     *     none
     * @param given the lookup an extension was given, asked for what the application does not have
     */
    ApplicationLookup(Supplier<? extends Instance<T>> application, Instance<T> given) {
        this.application = application;
        this.given = given;
    }

    /**
     * @param lookup the lookup an extension was given
     * @return a lookup that asks the container of the calling thread first
     */
    static Instance<Object> of(Instance<Object> lookup) {
        return new ApplicationLookup<>(ApplicationBeans::container, lookup);
    }

    private Instance<T> chosen() {
        Instance<T> first = application.get();
        return first != null && !first.isUnsatisfied() ? first : given;
    }

    @Override
    public Instance<T> select(Annotation... qualifiers) {
        return new ApplicationLookup<>(
                () -> {
                    Instance<T> first = application.get();
                    return first == null ? null : first.select(qualifiers);
                },
                given.select(qualifiers));
    }

    @Override
    public <U extends T> Instance<U> select(Class<U> subtype, Annotation... qualifiers) {
        return new ApplicationLookup<>(
                () -> {
                    Instance<T> first = application.get();
                    return first == null ? null : first.select(subtype, qualifiers);
                },
                given.select(subtype, qualifiers));
    }

    @Override
    public <U extends T> Instance<U> select(TypeLiteral<U> subtype, Annotation... qualifiers) {
        return new ApplicationLookup<>(
                () -> {
                    Instance<T> first = application.get();
                    return first == null ? null : first.select(subtype, qualifiers);
                },
                given.select(subtype, qualifiers));
    }

    @Override
    public boolean isUnsatisfied() {
        return chosen().isUnsatisfied();
    }

    @Override
    public boolean isAmbiguous() {
        return chosen().isAmbiguous();
    }

    @Override
    public void destroy(T instance) {
        chosen().destroy(instance);
    }

    @Override
    public Handle<T> getHandle() {
        return chosen().getHandle();
    }

    @Override
    public Iterable<? extends Handle<T>> handles() {
        return chosen().handles();
    }

    @Override
    public T get() {
        return chosen().get();
    }

    @Override
    public Iterator<T> iterator() {
        return chosen().iterator();
    }
}
