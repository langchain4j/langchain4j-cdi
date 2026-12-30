package dev.langchain4j.cdi.core.langchain4j.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentSuiteTestHelper;
import io.helidon.microprofile.testing.junit5.HelidonTest;
import jakarta.inject.Inject;
import jakarta.ws.rs.client.WebTarget;
import org.junit.jupiter.api.Test;

/** The scenarios of Jakarta Agentic AI on Helidon, through the build-compatible extension. */
@HelidonTest
public class HelidonAgentSuiteIntegrationTest {

    @Inject
    WebTarget target;

    @Test
    public void phasesRunInOrder() {
        AgentSuiteTestHelper.phasesRunInOrder(target);
    }

    @Test
    public void aDecisionStopsTheWorkflow() {
        AgentSuiteTestHelper.aDecisionStopsTheWorkflow(target);
    }

    @Test
    public void aResultGivesItsDetailsToLaterPhases() {
        AgentSuiteTestHelper.aResultGivesItsDetailsToLaterPhases(target);
    }

    @Test
    public void theMostSpecificHandlerTakesTheException() {
        AgentSuiteTestHelper.theMostSpecificHandlerTakesTheException(target);
    }

    @Test
    public void anUnhandledExceptionReachesTheCodeThatFiredTheEvent() {
        AgentSuiteTestHelper.anUnhandledExceptionReachesTheCodeThatFiredTheEvent(target);
    }

    @Test
    public void aQualifiedEventTriggersTheAgentsThatObserveIt() {
        AgentSuiteTestHelper.aQualifiedEventTriggersTheAgentsThatObserveIt(target);
    }

    @Test
    public void aWorkflowScopedBeanLivesForOneWorkflow() {
        AgentSuiteTestHelper.aWorkflowScopedBeanLivesForOneWorkflow(target);
    }

    @Test
    public void theWorkflowScopeIsNotActiveOutsideAWorkflow() {
        AgentSuiteTestHelper.theWorkflowScopeIsNotActiveOutsideAWorkflow(target);
    }

    @Test
    public void aNestedWorkflowHasItsOwnScope() {
        AgentSuiteTestHelper.aNestedWorkflowHasItsOwnScope(target);
    }

    @Test
    public void concurrentWorkflowsDoNotShareState() {
        AgentSuiteTestHelper.concurrentWorkflowsDoNotShareState(target);
    }

    @Test
    public void theModelRemembersTheWorkflowOnly() {
        AgentSuiteTestHelper.theModelRemembersTheWorkflowOnly(target);
    }

    @Test
    public void theModelAnswersWithAnObject() {
        AgentSuiteTestHelper.theModelAnswersWithAnObject(target);
    }

    @Test
    public void aModelFailureIsAnLlmException() {
        AgentSuiteTestHelper.aModelFailureIsAnLlmException(target);
    }

    @Test
    public void anInputGuardrailRefusesAPrompt() {
        AgentSuiteTestHelper.anInputGuardrailRefusesAPrompt(target);
    }

    @Test
    public void interceptorsRunAroundThePhases() {
        AgentSuiteTestHelper.interceptorsRunAroundThePhases(target);
    }

    @Test
    public void aPhaseTakesAQualifiedBeanAndAnInstance() {
        AgentSuiteTestHelper.aPhaseTakesAQualifiedBeanAndAnInstance(target);
    }

    @Test
    public void theModelCallsATool() {
        AgentSuiteTestHelper.theModelCallsATool(target);
    }

    @Test
    public void theAgentRunnerRunsAnAgent() {
        AgentSuiteTestHelper.theAgentRunnerRunsAnAgent(target);
    }

    @Test
    public void anAgentIsAStepOfASequence() {
        AgentSuiteTestHelper.anAgentIsAStepOfASequence(target);
    }

    @Test
    public void anAsynchronousEventTriggersAnAgent() {
        AgentSuiteTestHelper.anAsynchronousEventTriggersAnAgent(target);
    }

    @Test
    public void theAgentRunnerReportsAFailedWorkflow() {
        AgentSuiteTestHelper.theAgentRunnerReportsAFailedWorkflow(target);
    }

    @Test
    public void everyScenarioIsATest() {
        AgentSuiteTestHelper.everyScenarioIsATestOf(HelidonAgentSuiteIntegrationTest.class);
    }

    @Test
    public void theConfiguredModelAnswersAnAgentWithoutSettings() {
        // The chat model the configuration names is ChatModelMock
        AgentSuiteTestHelper.theConfiguredModelAnswersAnAgentWithoutSettings(target, "ok");
    }
}
