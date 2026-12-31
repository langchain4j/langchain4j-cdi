package dev.langchain4j.cdi.core.integrationtests;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.langchain4j.cdi.integrationtests.agentscope.AgentScopeRestService;
import dev.langchain4j.cdi.integrationtests.agentscope.AgentScopeTestHelper;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.Invocation;
import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.NewCookie;
import jakarta.ws.rs.core.Response;
import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import org.jboss.arquillian.container.test.api.Deployment;
import org.jboss.arquillian.junit5.ArquillianExtension;
import org.jboss.arquillian.test.api.ArquillianResource;
import org.jboss.shrinkwrap.api.spec.WebArchive;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks on a Jakarta EE server that the agentic scope lives as long as the request or the session of its agent. */
@ExtendWith(ArquillianExtension.class)
public class AgentScopeArquillianTest {

    @SuppressWarnings("unused")
    @Deployment
    public static WebArchive createDeployment() throws IOException, URISyntaxException {
        return AgentSuiteArchive.create("agent-scope-test.war")
                .addPackage(AgentScopeRestService.class.getPackage())
                .addClasses(
                        AgentScopeArquillianTest.class,
                        SessionVisitsAgentService.class,
                        SessionCallerAgentService.class,
                        RequestOfSessionAgentService.class,
                        SharedOfSessionAgentService.class,
                        SessionCounterAgentService.class,
                        SessionScopeRestService.class);
    }

    @SuppressWarnings("unused")
    @ArquillianResource
    private URL baseURL;

    private void check(Consumer<WebTarget> scenario) {
        try (Client client = ClientBuilder.newClient()) {
            scenario.accept(client.target(baseURL.toString()));
        }
    }

    @Test
    public void agenticScopeLivesAsLongAsTheRequest() {
        check(AgentScopeTestHelper::agenticScopeLivesAsLongAsTheRequest);
    }

    @Test
    public void chatMemoryOfANestedSubAgentLivesAsLongAsTheRequest() {
        check(AgentScopeTestHelper::chatMemoryOfANestedSubAgentLivesAsLongAsTheRequest);
    }

    @Test
    public void anApplicationScopedCallerOfARequestScopedAgentStartsAfresh() {
        check(AgentScopeTestHelper::anApplicationScopedCallerOfARequestScopedAgentStartsAfresh);
    }

    @Test
    public void requestScopedSubAgentsWorkOnTheScopeOfTheirCaller() {
        check(AgentScopeTestHelper::requestScopedSubAgentsWorkOnTheScopeOfTheirCaller);
    }

    @Test
    public void aDependentSubAgentWorksOnTheScopeOfItsCaller() {
        check(AgentScopeTestHelper::aDependentSubAgentWorksOnTheScopeOfItsCaller);
    }

    @Test
    public void anAgentCalledDirectlyAndByASharedAgentKeepsItsOwnScope() {
        check(AgentScopeTestHelper::anAgentCalledDirectlyAndByASharedAgentKeepsItsOwnScope);
    }

    @Test
    public void anAgentCalledByASharedAgentThenDirectlyKeepsItsOwnScope() {
        check(AgentScopeTestHelper::anAgentCalledByASharedAgentThenDirectlyKeepsItsOwnScope);
    }

    @Test
    public void anAgentCalledDirectlyAndByARequestScopedAgentKeepsItsOwnScope() {
        check(AgentScopeTestHelper::anAgentCalledDirectlyAndByARequestScopedAgentKeepsItsOwnScope);
    }

    @Test
    public void agenticScopeLivesAsLongAsTheSession() {
        check(base -> {
            Map<String, NewCookie> first = new HashMap<>();
            Map<String, NewCookie> second = new HashMap<>();
            try {
                assertEquals("1", get(base, "visit", first));
                assertFalse(first.isEmpty(), "no session cookie");
                // another request of the same session, then another session
                assertEquals("2", get(base, "visit", first));
                assertEquals("1", get(base, "visit", second));
                // an agentic scope for each session, and two messages for each visit
                AgentScopeTestHelper.awaitState(base, "2,6");

                assertEquals("true", get(base, "end", first));
                AgentScopeTestHelper.awaitState(base, "1,2");
                assertEquals("2", get(base, "visit", second));
            } finally {
                // the other tests count what is alive
                get(base, "end", first);
                get(base, "end", second);
            }
            AgentScopeTestHelper.awaitState(base, "0,0");
        });
    }

    @Test
    public void requestScopedSubAgentOfASessionScopedAgentRemembersTheSession() {
        check(base -> {
            Map<String, NewCookie> session = new HashMap<>();
            try {
                assertEquals("1", get(base, "visit-caller", session));
                // the end of the request destroys the sub-agent, not what it said for the session
                AgentScopeTestHelper.awaitState(base, "1,2");
                assertEquals("2", get(base, "visit-caller", session));
                AgentScopeTestHelper.awaitState(base, "1,4");
            } finally {
                get(base, "end", session);
            }
            AgentScopeTestHelper.awaitState(base, "0,0");
        });
    }

    @Test
    public void sessionScopedSubAgentOfARequestScopedAgentWorksOnTheScopeOfTheRequest() {
        check(base -> {
            Map<String, NewCookie> session = new HashMap<>();
            try {
                assertEquals("1", get(base, "visit", session));
                assertEquals("1", get(base, "visit-from-request", session));
                assertEquals("2", get(base, "visit", session));
                // only the two visits of the session are left
                AgentScopeTestHelper.awaitState(base, "1,4");
            } finally {
                get(base, "end", session);
            }
            AgentScopeTestHelper.awaitState(base, "0,0");
        });
    }

    @Test
    public void sessionScopedSubAgentOfAnApplicationScopedAgentStartsAfresh() {
        check(base -> {
            Map<String, NewCookie> first = new HashMap<>();
            Map<String, NewCookie> second = new HashMap<>();
            try {
                assertEquals("1", get(base, "count", first));
                // one caller for both sessions: neither sees the visits of the other, nor those of the session itself
                assertEquals("1", get(base, "visit-from-shared", first));
                assertEquals("1", get(base, "visit-from-shared", second));
                assertEquals("2", get(base, "count", first));
                AgentScopeTestHelper.awaitState(base, "1,0");

                // the caller outlives the session its sub-agent was first taken from
                assertEquals("true", get(base, "end", first));
                assertEquals("1", get(base, "visit-from-shared", second));
            } finally {
                get(base, "end", first);
                get(base, "end", second);
            }
            AgentScopeTestHelper.awaitState(base, "0,0");
        });
    }

    /** Sends a request with the cookies of a session, and keeps those the response sets. */
    private static String get(WebTarget base, String path, Map<String, NewCookie> cookies) {
        Invocation.Builder request = base.path("agent-scope-session/" + path).request(MediaType.TEXT_PLAIN);
        cookies.values().forEach(cookie -> request.cookie(cookie.getName(), cookie.getValue()));
        try (Response response = request.get()) {
            String body = response.readEntity(String.class);
            assertEquals(200, response.getStatus(), body);
            cookies.putAll(response.getCookies());
            return body;
        }
    }
}
