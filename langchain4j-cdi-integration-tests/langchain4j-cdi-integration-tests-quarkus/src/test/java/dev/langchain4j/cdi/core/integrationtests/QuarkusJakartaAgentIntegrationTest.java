package dev.langchain4j.cdi.core.integrationtests;

import static org.assertj.core.api.Assertions.assertThat;

import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.core.MediaType;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/** A Jakarta Agentic AI agent on Quarkus, through the build-compatible extension. */
@QuarkusTest
public class QuarkusJakartaAgentIntegrationTest {

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    private String get(String path, String item, int quantity) {
        try (Client client = ClientBuilder.newClient()) {
            return client.target("http://localhost:" + port + "/jakarta-agent/" + path)
                    .queryParam("item", item)
                    .queryParam("quantity", quantity)
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);
        }
    }

    @Test
    public void anEventRunsTheWorkflowOnceOnOneInstance() {
        assertThat(get("fire", "pens", 4)).isEqualTo("received pens,priced 12 ok,phases 4");
    }

    @Test
    public void aDecisionStopsTheWorkflow() {
        assertThat(get("fire", "pens", 500)).isEqualTo("received pens,phases 2");
    }

    @Test
    public void aHandledExceptionLetsTheWorkflowGoOn() {
        // The decision failed and its handler returned: the action runs
        assertThat(get("fire", "pens", -1)).startsWith("received pens,handled negative,priced -3 ok");
    }

    @Test
    public void anUnhandledExceptionReachesTheCodeThatFiredTheEvent() {
        assertThat(get("fire", "pens", 0))
                .isEqualTo("received pens,phases 3,failed IllegalArgumentException nothing ordered");
    }

    @Test
    public void theAgentRunnerRunsTheAgentWithoutAnEvent() {
        assertThat(get("run", "ink", 2)).isEqualTo("COMPLETED 6");
        assertThat(get("run", "ink", 500)).isEqualTo("STOPPED nothing");
    }

    @Test
    public void theModelOfAnAgentCallsItsToolAndAPhaseTakesABeanNothingInjects() {
        try (Client client = ClientBuilder.newClient()) {
            String journal = client.target("http://localhost:" + port + "/jakarta-agent-tool")
                    .queryParam("text", "hello")
                    .request(MediaType.TEXT_PLAIN)
                    .get(String.class);

            assertThat(journal).isEqualTo("tool ran,in stock tool:original");
        }
    }

    @Test
    public void anAsynchronousTriggerRunsTheWorkflowAndReportsItsFailure() {
        try (Client client = ClientBuilder.newClient()) {
            var target = client.target("http://localhost:" + port + "/jakarta-agent/later");

            assertThat(target.queryParam("item", "ink")
                            .request(MediaType.TEXT_PLAIN)
                            .get(String.class))
                    .isEqualTo("later ink");
            assertThat(target.queryParam("item", "")
                            .request(MediaType.TEXT_PLAIN)
                            .get(String.class))
                    .isEqualTo("later ,failed no item");
        }
    }

    @Test
    public void theAgentIsAStepOfASequence() {
        assertThat(get("sequence", "paper", 5)).isEqualTo("paper 15");
    }
}
