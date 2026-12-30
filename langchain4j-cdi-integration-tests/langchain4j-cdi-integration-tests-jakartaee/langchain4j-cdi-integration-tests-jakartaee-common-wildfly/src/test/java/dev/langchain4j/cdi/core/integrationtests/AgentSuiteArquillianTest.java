package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentSuiteRestService;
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * The scenarios of Jakarta Agentic AI on a Jakarta EE server, through the portable extension. The server has none of
 * it: the API, the core module and the extension are libraries of the archive.
 */
@ExtendWith(ArquillianExtension.class)
public class AgentSuiteArquillianTest {

    @SuppressWarnings("unused")
    @Deployment
    public static WebArchive createDeployment() throws IOException, URISyntaxException {
        return AgentSuiteArchive.create("agent-suite-test.war")
                // The agents of the scenarios, what they need, their REST resource and the checks
                .addPackage(AgentSuiteRestService.class.getPackage())
                .addClasses(
                        AgentSuiteArquillianTest.class,
                        ValidatedAgent.class,
                        ValidatedAgent.Request.class,
                        ValidatedRestService.class,
                        FailureOrigin.class);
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
    public void phasesRunInOrder() {
        check(AgentSuiteTestHelper::phasesRunInOrder);
    }

    @Test
    public void aDecisionStopsTheWorkflow() {
        check(AgentSuiteTestHelper::aDecisionStopsTheWorkflow);
    }

    @Test
    public void aResultGivesItsDetailsToLaterPhases() {
        check(AgentSuiteTestHelper::aResultGivesItsDetailsToLaterPhases);
    }

    @Test
    public void theMostSpecificHandlerTakesTheException() {
        check(AgentSuiteTestHelper::theMostSpecificHandlerTakesTheException);
    }

    @Test
    public void anUnhandledExceptionReachesTheCodeThatFiredTheEvent() {
        check(AgentSuiteTestHelper::anUnhandledExceptionReachesTheCodeThatFiredTheEvent);
    }

    @Test
    public void aQualifiedEventTriggersTheAgentsThatObserveIt() {
        check(AgentSuiteTestHelper::aQualifiedEventTriggersTheAgentsThatObserveIt);
    }

    @Test
    public void aWorkflowScopedBeanLivesForOneWorkflow() {
        check(AgentSuiteTestHelper::aWorkflowScopedBeanLivesForOneWorkflow);
    }

    @Test
    public void theWorkflowScopeIsNotActiveOutsideAWorkflow() {
        check(AgentSuiteTestHelper::theWorkflowScopeIsNotActiveOutsideAWorkflow);
    }

    @Test
    public void aNestedWorkflowHasItsOwnScope() {
        check(AgentSuiteTestHelper::aNestedWorkflowHasItsOwnScope);
    }

    @Test
    public void concurrentWorkflowsDoNotShareState() {
        check(AgentSuiteTestHelper::concurrentWorkflowsDoNotShareState);
    }

    @Test
    public void theModelRemembersTheWorkflowOnly() {
        check(AgentSuiteTestHelper::theModelRemembersTheWorkflowOnly);
    }

    @Test
    public void theModelAnswersWithAnObject() {
        check(AgentSuiteTestHelper::theModelAnswersWithAnObject);
    }

    @Test
    public void aModelFailureIsAnLlmException() {
        check(AgentSuiteTestHelper::aModelFailureIsAnLlmException);
    }

    @Test
    public void anInputGuardrailRefusesAPrompt() {
        check(AgentSuiteTestHelper::anInputGuardrailRefusesAPrompt);
    }

    @Test
    public void interceptorsRunAroundThePhases() {
        check(AgentSuiteTestHelper::interceptorsRunAroundThePhases);
    }

    @Test
    public void aPhaseTakesAQualifiedBeanAndAnInstance() {
        check(AgentSuiteTestHelper::aPhaseTakesAQualifiedBeanAndAnInstance);
    }

    @Test
    public void theModelCallsATool() {
        check(AgentSuiteTestHelper::theModelCallsATool);
    }

    @Test
    public void theAgentRunnerRunsAnAgent() {
        check(AgentSuiteTestHelper::theAgentRunnerRunsAnAgent);
    }

    @Test
    public void anAgentIsAStepOfASequence() {
        check(AgentSuiteTestHelper::anAgentIsAStepOfASequence);
    }

    @Test
    public void anAsynchronousEventTriggersAnAgent() {
        check(AgentSuiteTestHelper::anAsynchronousEventTriggersAnAgent);
    }

    @Test
    public void theAgentRunnerReportsAFailedWorkflow() {
        check(AgentSuiteTestHelper::theAgentRunnerReportsAFailedWorkflow);
    }

    @Test
    public void everyScenarioIsATest() {
        AgentSuiteTestHelper.everyScenarioIsATestOf(AgentSuiteArquillianTest.class);
    }

    @Test
    public void theConfiguredModelAnswersAnAgentWithoutSettings() {
        // The archive has two chat models: the one its configuration names labels its answers
        check(base -> AgentSuiteTestHelper.theConfiguredModelAnswersAnAgentWithoutSettings(
                base, "configured system=none;turn=1;hello there"));
    }

    @Test
    public void theParametersOfAPhaseAreValidated() {
        check(base -> {
            WebTarget validated = base.path("/agent-suite-ee/validated");
            AgentSuiteTestHelper.expect(
                    AgentSuiteTestHelper.get(validated.queryParam("text", "fine")), "trigger,action");
            // The action does not run, and the handler of the agent takes the violation
            AgentSuiteTestHelper.expect(
                    AgentSuiteTestHelper.get(validated.queryParam("text", " ")),
                    "trigger,invalid 1 refused by the engine");
        });
    }
}
