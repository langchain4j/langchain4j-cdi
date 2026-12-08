package dev.langchain4j.cdi.agent;

import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;

/** A mocked CDI lookup for agent tests: every bean is unresolvable until bound by name. */
final class TestLookup {

    private TestLookup() {}

    @SuppressWarnings("unchecked")
    static Instance<Object> lookup() {
        Instance<Object> unresolvable = mock(Instance.class);
        return mock(
                Instance.class,
                invocation -> invocation.getMethod().getName().equals("select")
                        ? unresolvable
                        : RETURNS_DEFAULTS.answer(invocation));
    }

    static void bind(Instance<Object> lookup, String name, Object bean) {
        bind(lookup, name, Object.class, bean);
    }

    /** Binds a bean that the code under test looks up by the given type and name. */
    @SuppressWarnings("unchecked")
    static <T> void bind(Instance<Object> lookup, String name, Class<T> type, T bean) {
        Instance<T> instance = mock(Instance.class);
        when(instance.isResolvable()).thenReturn(true);
        when(instance.get()).thenReturn(bean);
        doReturn(instance).when(lookup).select(type, NamedLiteral.of(name));
    }
}
