package dev.langchain4j.cdi.agenticai.buildcompatible;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.enterprise.inject.build.compatible.spi.BuildCompatibleExtension;
import java.util.ServiceLoader;
import org.junit.jupiter.api.Test;

class AgenticAiBuildCompatibleExtensionRegistrationTest {

    @Test
    void theExtensionIsRegisteredForTheServiceLoader() {
        assertThat(ServiceLoader.load(BuildCompatibleExtension.class).stream().map(ServiceLoader.Provider::type))
                .contains(AgenticAiBuildCompatibleExtension.class);
    }
}
