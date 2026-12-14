package dev.langchain4j.cdi.core.integrationtests;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/**
 * Integration test of the tool guardrails on Quarkus: the input guardrail named by {@code toolInputGuardrailNames}
 * rewrites the argument of the tool call, its configuration named by {@code toolInputGuardrailsConfigName} turns the
 * rewrite note off, and the output guardrail declared with {@code @ToolOutputGuardrails} on the tool is the CDI bean of
 * its class. Both guardrails use an injected bean.
 */
@QuarkusTest
public class QuarkusToolGuardrailIntegrationTest {

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    @Test
    public void testAiServiceToolCallGoesThroughTheToolGuardrails() {
        assertThat(get("ai-service")).isEqualTo("echo:rewritten:checked");
    }

    @Test
    public void testAgentToolCallGoesThroughTheToolGuardrails() {
        assertThat(get("agent")).isEqualTo("echo:rewritten:checked");
    }

    private String get(String path) {
        try (Client client = ClientBuilder.newClient()) {
            return client.target("http://localhost:" + port + "/tool-guardrail/" + path)
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);
        }
    }
}
