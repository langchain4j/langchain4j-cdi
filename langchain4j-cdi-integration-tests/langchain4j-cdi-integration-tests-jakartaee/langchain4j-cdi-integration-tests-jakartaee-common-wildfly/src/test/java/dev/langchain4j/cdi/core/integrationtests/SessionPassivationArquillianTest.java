package dev.langchain4j.cdi.core.integrationtests;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.langchain4j.cdi.integrationtests.agentscope.AgentScopeRestService;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.concurrent.TimeUnit;
import org.jboss.arquillian.container.test.api.Deployer;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.shrinkwrap.api.asset.StringAsset;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks what is left of a session, and of its agents, once WildFly has passivated it to make room for others. */
@ExtendWith(ArquillianExtension.class)
public class SessionPassivationArquillianTest {

    private static final int OTHER_SESSIONS = 3;

    private static final String DEPLOYMENT = "session-passivation";

    /** Arquillian does not give the URL of a deployment it does not manage. */
    private static final String BASE_URL = "http://localhost:8080/session-passivation-test/";

    @ArquillianResource
    private Deployer deployer;

    /** Not testable: the web fragment Arquillian adds to a testable archive makes it not distributable. */
    @SuppressWarnings("unused")
    @Deployment(name = DEPLOYMENT, managed = false, testable = false)
    public static WebArchive createDeployment() throws IOException, URISyntaxException {
        return AgentSuiteArchive.create("session-passivation-test.war")
                .addPackage(AgentScopeRestService.class.getPackage())
                .addClasses(
                        SessionCounterAgentService.class,
                        SessionChatAiService.class,
                        InstanceMemories.class,
                        PassivationRestService.class,
                        PassivationRestService.VisitCount.class)
                .addAsWebInfResource(new StringAsset("""
                                <web-app xmlns="https://jakarta.ee/xml/ns/jakartaee" version="6.0">
                                    <distributable/>
                                </web-app>"""), "web.xml")
                .addAsWebInfResource(new StringAsset("""
                                <jboss-web>
                                    <max-active-sessions>1</max-active-sessions>
                                </jboss-web>"""), "jboss-web.xml");
    }

    /** The tests deploy the application themselves, since one of them deploys it again. */
    private void whileDeployed(Scenario scenario) throws Exception {
        deployer.deploy(DEPLOYMENT);
        try {
            scenario.run();
        } finally {
            deployer.undeploy(DEPLOYMENT);
        }
    }

    private interface Scenario {
        void run() throws Exception;
    }

    @Test
    public void attributesSurviveThePassivationOfTheSession() throws Exception {
        whileDeployed(() -> checkPassivation("1", "2", "attribute"));
    }

    @Test
    public void aSessionScopedAgentSurvivesThePassivationOfTheSession() throws Exception {
        whileDeployed(() -> checkPassivation("1,1", "2,2", "agent"));
    }

    @Test
    public void aSessionScopedAiServiceSurvivesThePassivationOfTheSession() throws Exception {
        whileDeployed(() -> checkPassivation("1,system=none;turn=1;hello", "2,system=none;turn=2;hello", "ai-service"));
    }

    private void checkPassivation(String first, String afterActivation, String path) throws Exception {
        HttpClient session = newSession();
        assertEquals(first, get(session, "passivation/" + path));
        int activations = activations();
        passivate();

        assertEquals(afterActivation, get(session, "passivation/" + path));
        assertEquals(activations + 1, activations());
    }

    @Test
    public void theAgentIsReleasedWhenItsSessionExpiresPassivated() throws Exception {
        whileDeployed(() -> {
            HttpClient session = newSession();
            assertEquals("1,1", get(session, "passivation/agent"));
            assertEquals("3", get(session, "passivation/expire-soon"));
            passivate();
            assertEquals("1,0", get(newSession(), "agent-scope/state"));

            awaitNoAgenticScope();
        });
    }

    @Test
    public void theSessionSurvivesARedeploymentAndItsAgentStartsAfresh() throws Exception {
        whileDeployed(() -> {
            HttpClient session = newSession();
            assertEquals("1,1", get(session, "passivation/agent"));
            assertEquals("2,2", get(session, "passivation/agent"));

            deployer.undeploy(DEPLOYMENT);
            deployer.deploy(DEPLOYMENT);

            assertEquals("3,1", get(session, "passivation/agent"));
            assertEquals("4,2", get(session, "passivation/agent"));
            assertEquals("3", get(session, "passivation/expire-soon"));
            awaitNoAgenticScope();
        });
    }

    @Test
    public void theSessionSurvivesARedeploymentAndItsAiServiceStartsAfresh() throws Exception {
        whileDeployed(() -> {
            HttpClient session = newSession();
            assertEquals("1,system=none;turn=1;hello", get(session, "passivation/ai-service"));
            assertEquals("2,system=none;turn=2;hello", get(session, "passivation/ai-service"));

            deployer.undeploy(DEPLOYMENT);
            deployer.deploy(DEPLOYMENT);

            assertEquals("3,system=none;turn=1;hello", get(session, "passivation/ai-service"));
            assertEquals("4,system=none;turn=2;hello", get(session, "passivation/ai-service"));
        });
    }

    /** Opens other sessions, for the server to passivate the least recently used, which it does asynchronously. */
    private void passivate() throws Exception {
        for (int i = 0; i < OTHER_SESSIONS; i++) {
            get(newSession(), "passivation/attribute");
        }
        Thread.sleep(1000);
    }

    private void awaitNoAgenticScope() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        String state = get(newSession(), "agent-scope/state");
        while (!"0,0".equals(state) && System.nanoTime() < deadline) {
            Thread.sleep(200);
            state = get(newSession(), "agent-scope/state");
        }
        assertEquals("0,0", state);
    }

    private int activations() throws Exception {
        return Integer.parseInt(get(newSession(), "passivation/activations"));
    }

    private static HttpClient newSession() {
        return HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
    }

    private String get(HttpClient client, String path) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder(URI.create(BASE_URL + path)).build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode(), response.body());
        return response.body();
    }
}
