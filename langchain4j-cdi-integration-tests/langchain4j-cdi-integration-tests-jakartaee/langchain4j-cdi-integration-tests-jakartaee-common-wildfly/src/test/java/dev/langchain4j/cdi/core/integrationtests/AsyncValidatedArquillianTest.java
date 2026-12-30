package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentSuiteTestHelper;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.WebTarget;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.function.Consumer;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * An application whose only agent is triggered asynchronously and has a validated parameter: no workflow ever runs on
 * the thread of a request, so the validator of the server is first asked on a thread that may lack the context of the
 * application. Open Liberty is such a server.
 */
// By name: the thread of the container first, so that the validator is first asked where it may not work
@TestMethodOrder(MethodOrderer.MethodName.class)
@ExtendWith(ArquillianExtension.class)
public class AsyncValidatedArquillianTest {

    @SuppressWarnings("unused")
    @Deployment
    public static WebArchive createDeployment() throws IOException, URISyntaxException {
        return AgentSuiteArchive.create("async-validated-test.war")
                .addClasses(
                        AsyncValidatedArquillianTest.class,
                        AgentSuiteTestHelper.class,
                        AsyncValidatedAgent.class,
                        AsyncValidatedAgent.Request.class,
                        AsyncValidatedRestService.class,
                        FailureOrigin.class);
    }

    @SuppressWarnings("unused")
    @ArquillianResource
    private URL baseURL;

    private void check(Consumer<WebTarget> scenario) {
        try (Client client = ClientBuilder.newClient()) {
            scenario.accept(client.target(baseURL.toString()).path("/agent-suite-ee/async-validated"));
        }
    }

    @Test
    public void anAsynchronousEventOnAThreadOfTheContainer() {
        check(AsyncValidatedArquillianTest::validAndThenNot);
    }

    @Test
    public void anAsynchronousEventOnAThreadOfTheManagedExecutor() {
        check(validated -> validAndThenNot(validated.queryParam("executor", "managed")));
    }

    // The valid event first: the first workflow of the application then has to go all the way
    private static void validAndThenNot(WebTarget validated) {
        AgentSuiteTestHelper.expect(AgentSuiteTestHelper.get(validated.queryParam("text", "fine")), "trigger,action");
        AgentSuiteTestHelper.expect(
                AgentSuiteTestHelper.get(validated.queryParam("text", " ")), "trigger,invalid 1 refused by the engine");
    }
}
