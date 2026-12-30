package dev.langchain4j.cdi.core.integrationtests;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/**
 * An application that brings its own {@code LargeLanguageModel}: the one of LangChain4j CDI stays out of the way, and
 * the bean of the application, which nothing injects, is not removed when the application is built.
 */
@QuarkusTest
@TestProfile(QuarkusOwnModelIntegrationTest.OwnModel.class)
public class QuarkusOwnModelIntegrationTest {

    /** Builds the application with {@code OwnLargeLanguageModel}. */
    public static class OwnModel implements QuarkusTestProfile {
        @Override
        public String getConfigProfile() {
            return "own-model";
        }
    }

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    @Test
    public void theModelOfTheApplicationAnswersTheAgent() {
        try (Client client = ClientBuilder.newClient()) {
            String journal = client.target("http://localhost:" + port + "/jakarta-agent/fire")
                    .queryParam("item", "pens")
                    .queryParam("quantity", 4)
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);

            assertThat(journal).isEqualTo("received pens,priced 12 own,phases 4");
        }
    }
}
