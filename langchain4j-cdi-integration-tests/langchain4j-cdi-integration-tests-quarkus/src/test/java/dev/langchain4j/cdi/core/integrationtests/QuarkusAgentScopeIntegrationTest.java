package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentscope.AgentScopeTestHelper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.WebTarget;
import java.util.function.Consumer;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/** Checks on Quarkus that the agentic scope of a request-scoped agent lives as long as the request. */
@QuarkusTest
public class QuarkusAgentScopeIntegrationTest {

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    private void check(Consumer<WebTarget> scenario) {
        try (Client client = ClientBuilder.newClient()) {
            scenario.accept(client.target("http://localhost:" + port));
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
}
