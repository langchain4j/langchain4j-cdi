package dev.langchain4j.cdi.agenticai.workflow;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.se.SeContainer;
import org.jboss.weld.environment.se.Weld;
import org.junit.jupiter.api.Test;

class ApplicationBeansTest {

    @ApplicationScoped
    public static class Desk {}

    @Test
    void aThreadWithoutAContainerHasNone() {
        assertThat(ApplicationBeans.container()).isNull();
        assertThat(ApplicationBeans.manager()).isNull();
    }

    @Test
    void theContainerOfTheThreadIsTheOneOfTheApplication() {
        try (SeContainer container =
                new Weld().disableDiscovery().addBeanClasses(Desk.class).initialize()) {
            assertThat(ApplicationBeans.container()).isNotNull();
            assertThat(ApplicationBeans.manager().getBeans(Desk.class)).hasSize(1);
        }
    }
}
