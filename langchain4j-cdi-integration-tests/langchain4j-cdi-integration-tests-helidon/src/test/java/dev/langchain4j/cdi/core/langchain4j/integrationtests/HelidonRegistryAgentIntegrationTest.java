package dev.langchain4j.cdi.core.langchain4j.integrationtests;

import static org.assertj.core.api.Assertions.assertThat;

import io.helidon.microprofile.testing.junit5.HelidonTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import org.junit.jupiter.api.Test;

@HelidonTest
public class HelidonRegistryAgentIntegrationTest {

    @Inject
    WebTarget injectedTarget;

    @Test
    public void testRegistryAgentRunsAsSubAgent() {
        String result = injectedTarget
                .path("/registry-agent/0")
                .request(MediaType.TEXT_PLAIN)
                .get(String.class);

        assertThat(result).isEqualTo("Agent[registeredCounter]:2");
    }
}
