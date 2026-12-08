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
}
