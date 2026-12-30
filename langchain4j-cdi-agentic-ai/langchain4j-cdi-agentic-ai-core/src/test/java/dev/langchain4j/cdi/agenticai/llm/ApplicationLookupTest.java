package dev.langchain4j.cdi.agenticai.llm;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.literal.NamedLiteral;
import jakarta.enterprise.inject.se.SeContainer;
import jakarta.inject.Named;
import org.jboss.weld.environment.se.Weld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A lookup that does not see every bean of the application, as the one of an extension on Payara: two containers stand
 * for the archive of the extension and for the application.
 */
class ApplicationLookupTest {

    /** A bean both containers have. */
    @ApplicationScoped
    public static class Shared {}

    /** A bean of the application only. */
    @ApplicationScoped
    @Named("desk")
    public static class Desk {}

    /** A bean the application does not see: one the extension added to its own archive. */
    @ApplicationScoped
    public static class Added {}

    /** A bean nobody has. */
    public static class Nowhere {}

    private SeContainer extension;
    private SeContainer application;

    @BeforeEach
    void startContainers() {
        extension = new Weld("extension-archive")
                .disableDiscovery()
                .addBeanClasses(Shared.class, Added.class)
                .initialize();
        application = new Weld("application")
                .disableDiscovery()
                .addBeanClasses(Shared.class, Desk.class)
                .initialize();
    }

    @AfterEach
    void stopContainers() {
        application.close();
        extension.close();
    }

    private Instance<Object> lookup() {
        return new ApplicationLookup<>(() -> application, extension);
    }

    @Test
    void aBeanTheGivenLookupDoesNotSeeIsFoundInTheApplication() {
        assertThat(extension.select(Desk.class).isUnsatisfied()).isTrue();

        Instance<Desk> desk = lookup().select(Desk.class);

        assertThat(desk.isResolvable()).isTrue();
        Desk expected = application.select(Desk.class).get();
        assertThat(desk.get()).isSameAs(expected);
        assertThat(desk.getHandle().get()).isSameAs(expected);
        assertThat(desk.iterator().next()).isSameAs(expected);
    }

    @Test
    void aBeanIsFoundByItsNameToo() {
        Instance<Object> desk = lookup().select(NamedLiteral.of("desk"));

        assertThat(desk.isResolvable()).isTrue();
        assertThat(desk.get()).isInstanceOf(Desk.class);
        assertThat(lookup().select(Object.class, NamedLiteral.of("desk")).isResolvable())
                .isTrue();
    }

    @Test
    void theApplicationIsAskedFirst() {
        // Both have the bean: the one of the application answers
        assertThat(lookup().select(Shared.class).getHandle().getBean())
                .isSameAs(application.select(Shared.class).getHandle().getBean())
                .isNotSameAs(extension.select(Shared.class).getHandle().getBean());
    }

    @Test
    void whatTheApplicationDoesNotHaveComesFromTheGivenLookup() {
        assertThat(application.select(Added.class).isUnsatisfied()).isTrue();

        Instance<Added> added = lookup().select(Added.class);

        assertThat(added.isResolvable()).isTrue();
        assertThat(added.get()).isSameAs(extension.select(Added.class).get());
    }

    @Test
    void whatNobodyHasIsUnsatisfied() {
        Instance<Nowhere> nowhere = lookup().select(Nowhere.class);

        assertThat(nowhere.isUnsatisfied()).isTrue();
        assertThat(nowhere.isResolvable()).isFalse();
    }

    @Test
    void aThreadWithoutAContainerKeepsTheGivenLookup() {
        Instance<Object> lookup = new ApplicationLookup<>(() -> null, extension);

        assertThat(lookup.select(Shared.class).getHandle().getBean())
                .isSameAs(extension.select(Shared.class).getHandle().getBean());
        assertThat(lookup.select(Desk.class).isUnsatisfied()).isTrue();
    }
}
