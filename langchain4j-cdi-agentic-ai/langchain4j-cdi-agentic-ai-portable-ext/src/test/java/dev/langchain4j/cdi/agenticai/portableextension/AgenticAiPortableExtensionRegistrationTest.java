package dev.langchain4j.cdi.agenticai.portableextension;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.spi.Extension;
import java.util.ServiceLoader;
import org.jboss.weld.environment.se.Weld;
import org.jboss.weld.environment.se.WeldContainer;
import org.junit.jupiter.api.Test;

class AgenticAiPortableExtensionRegistrationTest {

    /** Weld SE refuses to start an archive without a bean class. */
    @ApplicationScoped
    static class AnyBean {}

    @Test
    void theExtensionIsRegisteredForTheServiceLoader() {
        assertThat(ServiceLoader.load(Extension.class).stream().map(ServiceLoader.Provider::type))
                .contains(AgenticAiPortableExtension.class);
    }

    @Test
    void aContainerStartsWithTheExtension() {
        try (WeldContainer container = new Weld()
                .disableDiscovery()
                .addBeanClass(AnyBean.class)
                .addExtension(new AgenticAiPortableExtension())
                .initialize()) {
            assertThat(container.isRunning()).isTrue();
        }
    }
}
