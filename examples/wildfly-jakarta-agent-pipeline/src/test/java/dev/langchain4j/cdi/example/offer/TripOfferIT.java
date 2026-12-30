package dev.langchain4j.cdi.example.offer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.container.test.api.RunAsClient;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.importer.ZipImporter;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Deploys the application on the WildFly server the build provisioned and asks the agent for an offer. The tests need
 * no Ollama: {@link OllamaStub} answers in its place, so the application runs as it is packaged, from the REST resource
 * to the HTTP request its chat model sends.
 */
@ExtendWith(ArquillianExtension.class)
@RunAsClient
class TripOfferIT {

    private static OllamaStub ollama;

    @BeforeAll
    static void startOllama() throws IOException {
        ollama = new OllamaStub();
    }

    @AfterAll
    static void stopOllama() {
        // Not started when its port was taken
        if (ollama != null) {
            ollama.close();
        }
    }

    /** The application as the build packaged it, under another name than the one the server already has. */
    @Deployment(testable = false)
    static WebArchive application() {
        return ShrinkWrap.create(ZipImporter.class, "trip-offer-test.war")
                .importFrom(new File("target/ROOT.war"))
                .as(WebArchive.class);
    }

    @ArquillianResource
    URL application;

    /**
     * The root of the test deployment; the application the server was provisioned with is at the root of the server.
     */
    private URI resource(String path) throws URISyntaxException {
        return application.toURI().resolve(path);
    }

    private static HttpResponse<String> ask(URI resource, String trip) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(resource)
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(trip))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void theLangChain4jAgentsUnderAJakartaAgentPrepareTheOffer() throws Exception {
        ollama.answerWith("Seats: 4", "Take the family car.");

        HttpResponse<String> response = ask(resource("offer"), "two weeks in Norway with two kids");

        assertEquals(200, response.statusCode(), response.body());
        assertEquals("Take the family car.", response.body());
        // One request for each LangChain4j agent
        assertEquals(2, ollama.requests().size());
        String analysis = ollama.requests().get(0);
        assertTrue(analysis.contains("You analyse trips for Miles of Smiles"), analysis);
        assertTrue(analysis.contains("two weeks in Norway with two kids"), analysis);
        // The second agent works from the answer of the first
        String writing = ollama.requests().get(1);
        assertTrue(writing.contains("You write to the customers of Miles of Smiles"), writing);
        assertTrue(writing.contains("Seats: 4"), writing);
    }

    @Test
    void theDecisionStopsTheWorkflowBeforeTheLangChain4jAgents() throws Exception {
        ollama.answerWith("Not asked");

        HttpResponse<String> response = ask(resource("offer"), "   ");

        assertEquals(400, response.statusCode());
        assertEquals("Describe your trip in a few sentences.", response.body());
        assertTrue(ollama.requests().isEmpty());
    }

    @Test
    void aLangChain4jAgentThatFailsIsReportedAsUnavailable() throws Exception {
        ollama.fail();

        HttpResponse<String> response = ask(resource("offer"), "a weekend in Paris");

        assertEquals(503, response.statusCode(), response.body());
        assertTrue(response.body().startsWith("The offer could not be prepared."), response.body());
        assertFalse(ollama.requests().isEmpty());
    }

    /** The application the server was provisioned with, at the root of the server. */
    @Test
    void theShippedApplicationAnswersToo() throws Exception {
        ollama.answerWith("Seats: 4", "Take the family car.");

        HttpResponse<String> response = ask(resource("/offer"), "two weeks in Norway with two kids");

        assertEquals(200, response.statusCode());
        assertEquals("Take the family car.", response.body());
    }
}
