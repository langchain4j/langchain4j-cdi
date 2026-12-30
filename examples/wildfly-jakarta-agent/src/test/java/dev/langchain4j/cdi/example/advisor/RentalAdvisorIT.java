package dev.langchain4j.cdi.example.advisor;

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
 * Deploys the application on the WildFly server the build provisioned and asks the agent for advice. The tests need no
 * Ollama: {@link OllamaStub} answers in its place, so the application runs as it is packaged, from the REST resource to
 * the HTTP request its chat model sends.
 */
@ExtendWith(ArquillianExtension.class)
@RunAsClient
class RentalAdvisorIT {

    private static final String ADVICE = "A \"family car\":\nthe mountains want room.";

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
        return ShrinkWrap.create(ZipImporter.class, "rental-advisor-test.war")
                .importFrom(new File("target/ROOT.war"))
                .as(WebArchive.class);
    }

    @ArquillianResource
    URL application;

    /**
     * The root of the test deployment; the application the server was provisioned with is at the root of the server.
     */
    private URI advice(String path) throws URISyntaxException {
        return application.toURI().resolve(path);
    }

    private static HttpResponse<String> ask(URI advice, String need) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(advice)
                .header("Content-Type", "text/plain")
                .POST(HttpRequest.BodyPublishers.ofString(need))
                .build();
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void anInquiryRunsTheWorkflowAndGetsItsAdvice() throws Exception {
        ollama.answerWith(ADVICE);

        HttpResponse<String> response = ask(advice("advice"), "a week in the mountains with two kids");

        assertEquals(200, response.statusCode());
        assertEquals(ADVICE, response.body());
        // One request, to the model of the configuration, with the system message of @LlmSettings and the prompt of
        // the action with the need in place
        assertEquals(1, ollama.requests().size());
        String sent = ollama.requests().get(0);
        assertTrue(sent.contains("llama3.1:latest"), sent);
        assertTrue(sent.contains("You work at the desk of Miles of Smiles"), sent);
        assertTrue(sent.contains("A customer needs a car for this: a week in the mountains with two kids"), sent);
    }

    @Test
    void theDecisionStopsTheWorkflowOfAnEmptyInquiry() throws Exception {
        ollama.answerWith(ADVICE);

        HttpResponse<String> response = ask(advice("advice"), "   ");

        assertEquals(400, response.statusCode());
        assertEquals("Tell us in a few words what you need the car for.", response.body());
        // The decision stopped the workflow before the action: the model was not asked
        assertTrue(ollama.requests().isEmpty());
    }

    @Test
    void aModelThatFailsIsReportedAsUnavailable() throws Exception {
        ollama.fail();

        HttpResponse<String> response = ask(advice("advice"), "a weekend in Paris");

        assertEquals(503, response.statusCode());
        assertTrue(response.body().startsWith("The model cannot be reached."), response.body());
        // Refused by the stub, not by a port nothing listens on
        assertFalse(ollama.requests().isEmpty());
    }

    /** The application the server was provisioned with, at the root of the server. */
    @Test
    void theShippedApplicationAnswersToo() throws Exception {
        ollama.answerWith(ADVICE);

        HttpResponse<String> response = ask(advice("/advice"), "a week in the mountains with two kids");

        assertEquals(200, response.statusCode());
        assertEquals(ADVICE, response.body());
    }
}
