package dev.langchain4j.cdi.agenticai.portableextension;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Any;
import jakarta.enterprise.inject.se.SeContainer;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.util.Nonbinding;
import jakarta.inject.Qualifier;
import java.lang.annotation.Annotation;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.List;
import java.util.Set;
import org.jboss.weld.environment.se.Weld;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The beans the container announced, which the deployment check falls back on where the manager of the extension does
 * not see the beans of the application (Payara).
 */
class AnnouncedBeansTest {

    @Qualifier
    @Retention(RetentionPolicy.RUNTIME)
    @Target({ElementType.TYPE, ElementType.PARAMETER})
    @interface Zone {
        String value();

        @Nonbinding
        String note() default "";
    }

    @ApplicationScoped
    @Zone(value = "north", note = "cold")
    public static class NorthDesk {}

    @ApplicationScoped
    public static class PlainDesk {}

    public static class Shelf<T> {}

    @ApplicationScoped
    @Zone("north")
    public static class BookShelf extends Shelf<String> {}

    /** The parameters to find a bean for. */
    @SuppressWarnings("unused")
    static void wanted(
            @Zone(value = "north", note = "warm") NorthDesk sameBindingMember,
            @Zone("south") NorthDesk otherBindingMember,
            @Zone("north") PlainDesk beanWithoutTheQualifier,
            @Zone("north") Shelf<String> parameterized,
            @Zone("north") String noSuchBean) {}

    private SeContainer container;
    private List<Bean<?>> announced;
    private Method wanted;

    @BeforeEach
    void startContainer() throws NoSuchMethodException {
        container = new Weld()
                .disableDiscovery()
                .addBeanClasses(NorthDesk.class, PlainDesk.class, BookShelf.class)
                .initialize();
        announced = List.copyOf(container.getBeanManager().getBeans(Object.class, Any.Literal.INSTANCE));
        wanted = AnnouncedBeansTest.class.getDeclaredMethod(
                "wanted", NorthDesk.class, NorthDesk.class, PlainDesk.class, Shelf.class, String.class);
    }

    @AfterEach
    void stopContainer() {
        container.close();
    }

    private boolean isAnnounced(int parameter) {
        Type type = wanted.getGenericParameterTypes()[parameter];
        Set<Annotation> qualifiers = Set.of(wanted.getParameterAnnotations()[parameter]);
        return AgenticAiPortableExtension.isAnnounced(announced, type, qualifiers);
    }

    @Test
    void aBeanWithTheQualifierIsAnnouncedWhateverItsNonbindingMembers() {
        assertThat(isAnnounced(0)).isTrue();
    }

    @Test
    void anotherBindingMemberIsAnotherQualifier() {
        assertThat(isAnnounced(1)).isFalse();
    }

    @Test
    void aBeanWithoutTheQualifierIsNotTheOne() {
        assertThat(isAnnounced(2)).isFalse();
    }

    @Test
    void aParameterizedTypeIsFoundByItsClass() {
        assertThat(isAnnounced(3)).isTrue();
    }

    @Test
    void aTypeNoBeanHasIsNotAnnounced() {
        assertThat(isAnnounced(4)).isFalse();
    }
}
