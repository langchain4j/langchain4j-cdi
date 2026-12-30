package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentSuiteTestHelper;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.ws.rs.client.Client;
import jakarta.ws.rs.client.ClientBuilder;
import jakarta.ws.rs.client.WebTarget;
import java.util.function.Consumer;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.junit.jupiter.api.Test;

/** The scenarios of Jakarta Agentic AI on Quarkus, through the build-compatible extension. */
@QuarkusTest
public class QuarkusAgentSuiteIntegrationTest {

    @ConfigProperty(name = "quarkus.http.test-port")
    int port;

    private void check(Consumer<WebTarget> scenario) {
        try (Client client = ClientBuilder.newClient()) {
            scenario.accept(client.target("http://localhost:" + port));
        }
    }

    @Test
    public void phasesRunInOrder() {
        check(base -> AgentSuiteTestHelper.phasesRunInOrder(base));
    }

    @Test
    public void aDecisionStopsTheWorkflow() {
        check(base -> AgentSuiteTestHelper.aDecisionStopsTheWorkflow(base));
    }

    @Test
    public void aResultGivesItsDetailsToLaterPhases() {
        check(base -> AgentSuiteTestHelper.aResultGivesItsDetailsToLaterPhases(base));
    }

    @Test
    public void theMostSpecificHandlerTakesTheException() {
        check(base -> AgentSuiteTestHelper.theMostSpecificHandlerTakesTheException(base));
    }

    @Test
    public void anUnhandledExceptionReachesTheCodeThatFiredTheEvent() {
        check(base -> AgentSuiteTestHelper.anUnhandledExceptionReachesTheCodeThatFiredTheEvent(base));
    }

    @Test
    public void aQualifiedEventTriggersTheAgentsThatObserveIt() {
        check(base -> AgentSuiteTestHelper.aQualifiedEventTriggersTheAgentsThatObserveIt(base));
    }

    @Test
    public void aWorkflowScopedBeanLivesForOneWorkflow() {
        check(base -> AgentSuiteTestHelper.aWorkflowScopedBeanLivesForOneWorkflow(base));
    }

    @Test
    public void theWorkflowScopeIsNotActiveOutsideAWorkflow() {
        check(base -> AgentSuiteTestHelper.theWorkflowScopeIsNotActiveOutsideAWorkflow(base));
    }

    @Test
    public void aNestedWorkflowHasItsOwnScope() {
        check(base -> AgentSuiteTestHelper.aNestedWorkflowHasItsOwnScope(base));
    }

    @Test
    public void concurrentWorkflowsDoNotShareState() {
        check(base -> AgentSuiteTestHelper.concurrentWorkflowsDoNotShareState(base));
    }

    @Test
    public void theModelRemembersTheWorkflowOnly() {
        check(base -> AgentSuiteTestHelper.theModelRemembersTheWorkflowOnly(base));
    }

    @Test
    public void theModelAnswersWithAnObject() {
        check(base -> AgentSuiteTestHelper.theModelAnswersWithAnObject(base));
    }

    @Test
    public void aModelFailureIsAnLlmException() {
        check(base -> AgentSuiteTestHelper.aModelFailureIsAnLlmException(base));
    }

    @Test
    public void anInputGuardrailRefusesAPrompt() {
        check(base -> AgentSuiteTestHelper.anInputGuardrailRefusesAPrompt(base));
    }

    @Test
    public void interceptorsRunAroundThePhases() {
        check(base -> AgentSuiteTestHelper.interceptorsRunAroundThePhases(base));
    }

    @Test
    public void aPhaseTakesAQualifiedBeanAndAnInstance() {
        check(base -> AgentSuiteTestHelper.aPhaseTakesAQualifiedBeanAndAnInstance(base));
    }

    @Test
    public void theModelCallsATool() {
        check(base -> AgentSuiteTestHelper.theModelCallsATool(base));
    }

    @Test
    public void theAgentRunnerRunsAnAgent() {
        check(base -> AgentSuiteTestHelper.theAgentRunnerRunsAnAgent(base));
    }

    @Test
    public void anAgentIsAStepOfASequence() {
        check(base -> AgentSuiteTestHelper.anAgentIsAStepOfASequence(base));
    }

    @Test
    public void anAsynchronousEventTriggersAnAgent() {
        check(base -> AgentSuiteTestHelper.anAsynchronousEventTriggersAnAgent(base));
    }

    @Test
    public void theAgentRunnerReportsAFailedWorkflow() {
        check(base -> AgentSuiteTestHelper.theAgentRunnerReportsAFailedWorkflow(base));
    }

    @Test
    public void everyScenarioIsATest() {
        AgentSuiteTestHelper.everyScenarioIsATestOf(QuarkusAgentSuiteIntegrationTest.class);
    }

    @Test
    public void theConfiguredModelAnswersAnAgentWithoutSettings() {
        // The chat model the configuration names is ChatModelMock
        check(base -> AgentSuiteTestHelper.theConfiguredModelAnswersAnAgentWithoutSettings(base, "ok"));
    }
}
