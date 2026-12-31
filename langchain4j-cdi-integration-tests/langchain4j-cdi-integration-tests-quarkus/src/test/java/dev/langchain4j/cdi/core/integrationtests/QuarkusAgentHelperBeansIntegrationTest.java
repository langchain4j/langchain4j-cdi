package dev.langchain4j.cdi.core.integrationtests;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/**
 * Integration test verifying that the beans named by {@code helperNames} are used as the helper objects of an agent on
 * Quarkus: they are referenced by name only, so ArC must not remove them.
 */
@QuarkusTest
public class QuarkusAgentHelperBeansIntegrationTest {

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    @Test
    public void testHelperMethodsRunOnTheInjectedBean() {
        try (Client client = ClientBuilder.newClient()) {
            Response response = client.target("http://localhost:" + port + "/helper-loop")
                    .request(MediaType.TEXT_PLAIN)
                    .get();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.readEntity(String.class)).isEqualTo("stopped at 3 of 3");
        }
    }

    @Test
    public void testNonAiAgentBeanRunsAsSubAgent() {
        try (Client client = ClientBuilder.newClient()) {
            String base = "http://localhost:" + port + "/helper-loop/non-ai/";

            // below the limit of 3 the bean adds it; at or above, its activation condition skips it
            assertThat(client.target(base + 0).request(MediaType.TEXT_PLAIN).get(String.class))
                    .isEqualTo("3");
            assertThat(client.target(base + 5).request(MediaType.TEXT_PLAIN).get(String.class))
                    .isEqualTo("5");
        }
    }

    @Test
    public void testComposedAgentRunsAsSubAgent() {
        try (Client client = ClientBuilder.newClient()) {
            String count = client.target("http://localhost:" + port + "/helper-loop/nested/0")
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);

            assertThat(count).isEqualTo("3");
        }
    }

    @Test
    public void testRegistryAgentRunsAsSubAgent() {
        try (Client client = ClientBuilder.newClient()) {
            String result = client.target("http://localhost:" + port + "/registry-agent/0")
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);

            assertThat(result).isEqualTo("Agent[registeredCounter]:2");
        }
    }
}
