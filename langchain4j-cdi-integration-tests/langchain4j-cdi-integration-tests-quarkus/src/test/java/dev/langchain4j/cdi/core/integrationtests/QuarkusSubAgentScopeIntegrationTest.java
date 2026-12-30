package dev.langchain4j.cdi.core.integrationtests;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/** Integration test of the composed agents run as sub-agents behind the client proxies of ArC. */
@QuarkusTest
public class QuarkusSubAgentScopeIntegrationTest {

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    @Test
    public void testRequestScopedSubAgentIsTheOneOfEachRequest() {
        String first = get("request");
        String second = get("request");
        String third = get("request");

        // one step of the caller and the two of the sub-agent, with a helper that belongs to the request
        assertThat(first).startsWith("3 alive ");
        assertThat(second).startsWith("3 alive ");
        assertThat(third).startsWith("3 alive ");
        assertThat(first).isNotEqualTo(second);
        assertThat(third).isNotIn(first, second);
    }

    @Test
    public void testRequestScopedSubAgentNeedsARequest() {
        // The caller exists already: only the sub-agent needs the request
        get("request");

        assertThat(get("no-request")).startsWith("ContextNotActiveException");
        assertThat(get("request")).startsWith("3 alive ");
    }

    @Test
    public void testCallerIsCreatedOutsideOfARequest() {
        assertThat(get("cold/create")).isEqualTo("Sequential<ColdRequestSequenceCallerAgentService>");
        assertThat(get("cold/run")).startsWith("3 alive ");
    }

    @Test
    public void testFailedCreationOfASubAgentIsReported() {
        assertThat(get("invalid")).startsWith("IllegalArgumentException").contains("itemsKey");
    }

    private String get(String path) {
        try (Client client = ClientBuilder.newClient()) {
            return client.target("http://localhost:" + port + "/sub-agent-scope/" + path)
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);
        }
    }
}
