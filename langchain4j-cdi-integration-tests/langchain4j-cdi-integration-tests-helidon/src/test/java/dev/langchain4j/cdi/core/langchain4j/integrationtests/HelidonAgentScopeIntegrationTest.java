package dev.langchain4j.cdi.core.langchain4j.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentscope.AgentScopeTestHelper;
import io.helidon.microprofile.testing.junit5.HelidonTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.client.WebTarget;
import org.junit.jupiter.api.Test;

/** Checks on Helidon that the agentic scope of a request-scoped agent lives as long as the request. */
@HelidonTest
public class HelidonAgentScopeIntegrationTest {

    @Inject
    WebTarget target;

    @Test
    public void agenticScopeLivesAsLongAsTheRequest() {
        AgentScopeTestHelper.agenticScopeLivesAsLongAsTheRequest(target);
    }

    @Test
    public void chatMemoryOfANestedSubAgentLivesAsLongAsTheRequest() {
        AgentScopeTestHelper.chatMemoryOfANestedSubAgentLivesAsLongAsTheRequest(target);
    }

    @Test
    public void anApplicationScopedCallerOfARequestScopedAgentStartsAfresh() {
        AgentScopeTestHelper.anApplicationScopedCallerOfARequestScopedAgentStartsAfresh(target);
    }

    @Test
    public void requestScopedSubAgentsWorkOnTheScopeOfTheirCaller() {
        AgentScopeTestHelper.requestScopedSubAgentsWorkOnTheScopeOfTheirCaller(target);
    }

    @Test
    public void aDependentSubAgentWorksOnTheScopeOfItsCaller() {
        AgentScopeTestHelper.aDependentSubAgentWorksOnTheScopeOfItsCaller(target);
    }

    @Test
    public void anAgentCalledDirectlyAndByASharedAgentKeepsItsOwnScope() {
        AgentScopeTestHelper.anAgentCalledDirectlyAndByASharedAgentKeepsItsOwnScope(target);
    }

    @Test
    public void anAgentCalledByASharedAgentThenDirectlyKeepsItsOwnScope() {
        AgentScopeTestHelper.anAgentCalledByASharedAgentThenDirectlyKeepsItsOwnScope(target);
    }

    @Test
    public void anAgentCalledDirectlyAndByARequestScopedAgentKeepsItsOwnScope() {
        AgentScopeTestHelper.anAgentCalledDirectlyAndByARequestScopedAgentKeepsItsOwnScope(target);
    }
}
