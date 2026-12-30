package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * The checks of the scenarios, one method for each, shared by the tests of the runtimes. Each takes the target of the
 * root of the application and throws an {@code AssertionError} when the application did not do what is expected.
 */
public final class AgentSuiteTestHelper {

    private static final int CONCURRENT_WORKFLOWS = 12;

    private AgentSuiteTestHelper() {}

    /**
     * The phases run in the order their {@code order} gives, each once, and the outcome takes what an action returned.
     *
     * @param base the root of the application
     */
    public static void phasesRunInOrder(WebTarget base) {
        expect(fire(base, "phases", "go"), "trigger,first,second,third,outcome GO");
    }

    /**
     * A decision that returns {@code false} ends the workflow: no later phase, no outcome.
     *
     * @param base the root of the application
     */
    public static void aDecisionStopsTheWorkflow(WebTarget base) {
        expect(fire(base, "phases", "stop"), "trigger,first,second");
    }

    /**
     * The details of the successful {@code Result} of a decision are a parameter of the later phases, and a failed one
     * ends the workflow.
     *
     * @param base the root of the application
     */
    public static void aResultGivesItsDetailsToLaterPhases(WebTarget base) {
        expect(fire(base, "result", "abc"), "trigger,quote 3 true,outcome");
        expect(fire(base, "result", ""), "trigger");
    }

    /**
     * The handler of the closest exception class takes the exception, and the workflow goes on with the next phase.
     *
     * @param base the root of the application
     */
    public static void theMostSpecificHandlerTakesTheException(WebTarget base) {
        expect(fire(base, "failing", "fine"), "trigger,risky,after");
        expect(fire(base, "failing", "missing"), "trigger,missing handler no file,after");
        expect(fire(base, "failing", "io"), "trigger,io handler no disk,after");
    }

    /**
     * An exception no handler takes ends the workflow and reaches the code that fired the event, as the cause of an
     * {@code ObserverException}.
     *
     * @param base the root of the application
     */
    public static void anUnhandledExceptionReachesTheCodeThatFiredTheEvent(WebTarget base) {
        expect(fire(base, "failing", "state"), "trigger,failed IllegalStateException no luck");
    }

    /**
     * An event triggers the agents whose trigger has its qualifiers, and no other.
     *
     * @param base the root of the application
     */
    public static void aQualifiedEventTriggersTheAgentsThatObserveIt(WebTarget base) {
        expect(fire(base, "alert", "smoke"), "any smoke");
        expectInAnyOrder(fire(base, "urgent-alert", "fire"), "any fire", "urgent fire");
    }

    /**
     * A {@code @WorkflowScoped} bean is the same for the agent and for the beans it calls, is destroyed with the
     * workflow, and the next workflow gets a new one.
     *
     * @param base the root of the application
     */
    public static void aWorkflowScopedBeanLivesForOneWorkflow(WebTarget base) {
        expect(fire(base, "scoped", "one"), "trigger one+action,notes destroyed");
        expect(fire(base, "scoped", "two"), "trigger two+action,notes destroyed");
    }

    /**
     * Outside a workflow there is no workflow scope.
     *
     * @param base the root of the application
     */
    public static void theWorkflowScopeIsNotActiveOutsideAWorkflow(WebTarget base) {
        expect(get(base.path("/agent-suite/outside")), "inactive");
    }

    /**
     * A workflow a phase starts has its own scope, ends before the phase goes on, and leaves the scope of the outer
     * workflow as it was.
     *
     * @param base the root of the application
     */
    public static void aNestedWorkflowHasItsOwnScope(WebTarget base) {
        expect(fire(base, "nested", "x"), "outer start,inner sees [],outer sees [outer]");
    }

    /**
     * Workflows of one agent that run at the same time have each their agent instance and their conversation.
     *
     * @param base the root of the application
     */
    public static void concurrentWorkflowsDoNotShareState(WebTarget base) {
        String root = base.getUri().toString().replaceAll("/+$", "");
        HttpClient client =
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        List<CompletableFuture<HttpResponse<String>>> responses = new ArrayList<>();
        for (int i = 0; i < CONCURRENT_WORKFLOWS; i++) {
            HttpRequest request = HttpRequest.newBuilder(URI.create(root + "/agent-suite/fire/concurrent?text=t" + i))
                    .header("Accept", MediaType.TEXT_PLAIN)
                    .GET()
                    .build();
            responses.add(client.sendAsync(request, HttpResponse.BodyHandlers.ofString()));
        }
        for (int i = 0; i < CONCURRENT_WORKFLOWS; i++) {
            HttpResponse<String> response;
            try {
                response = responses.get(i).get(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for workflow " + i, e);
            } catch (Exception e) {
                throw new AssertionError("Workflow " + i + " did not answer", e);
            }
            if (response.statusCode() != 200) {
                throw new AssertionError(
                        "Workflow " + i + " answered " + response.statusCode() + " " + response.body());
            }
            expect(response.body(), "t" + i + "=t" + i + " system=none;turn=1;echo t" + i);
        }
        // Without this the checks above would pass on a server that runs the workflows one after the other
        int peak = Integer.parseInt(get(base.path("/agent-suite/concurrent-peak")));
        if (peak < 2) {
            throw new AssertionError("The workflows did not run at the same time: at most " + peak + " together");
        }
    }

    /**
     * The model is sent the earlier queries of the workflow again, with the system message of the agent, and a new
     * workflow starts a new conversation.
     *
     * @param base the root of the application
     */
    public static void theModelRemembersTheWorkflowOnly(WebTarget base) {
        for (String word : List.of("invoice", "refund")) {
            String[] entries = fire(base, "model", word).split(",");
            expect(entries[0], "system=You are terse.;turn=1;first " + word);
            expect(entries[1], "system=You are terse.;turn=2;second " + word);
        }
    }

    /**
     * An answer in JSON is read as the class the agent asks for.
     *
     * @param base the root of the application
     */
    public static void theModelAnswersWithAnObject(WebTarget base) {
        String[] entries = fire(base, "model", "invoice").split(",");
        expect(entries[entries.length - 1], "triage invoice 7");
    }

    /**
     * A model that fails gives the phase an {@code LLMException}, which a handler of the agent takes.
     *
     * @param base the root of the application
     */
    public static void aModelFailureIsAnLlmException(WebTarget base) {
        expect(fire(base, "model-failure", "x"), "handled LLMException,after");
    }

    /**
     * The input guardrail of {@code @LlmSettings} lets a prompt through and refuses another.
     *
     * @param base the root of the application
     */
    public static void anInputGuardrailRefusesAPrompt(WebTarget base) {
        expect(fire(base, "guarded", "hello"), "system=none;turn=1;say hello");
        expect(fire(base, "guarded", "secret"), "refused");
    }

    /**
     * The interceptors bound to a phase run around it, the trigger included.
     *
     * @param base the root of the application
     */
    public static void interceptorsRunAroundThePhases(WebTarget base) {
        expect(fire(base, "traced", "x"), "before start,trigger,after start,before act,action,after act,outcome");
    }

    /**
     * The model calls the tool of {@code @LlmSettings}, a bean with its own dependencies, and answers with what it
     * returned; the outcome takes a bean that nothing injects as a parameter.
     *
     * @param base the root of the application
     */
    public static void theModelCallsATool(WebTarget base) {
        expect(fire(base, "tool", "42"), "tool said ticket 42 is open at the front office (signed)");
    }

    /**
     * A phase takes a bean of the application by its qualifier, and another one through an {@code Instance}.
     *
     * @param base the root of the application
     */
    public static void aPhaseTakesAQualifiedBeanAndAnInstance(WebTarget base) {
        expect(fire(base, "qualified", "parcel"), "parcel (urgent desk) (signed)");
    }

    /**
     * An agent without settings asks the chat model the configuration of the application names.
     *
     * @param base the root of the application
     * @param expected what that model answers to {@code hello there}
     */
    public static void theConfiguredModelAnswersAnAgentWithoutSettings(WebTarget base, String expected) {
        expect(fire(base, "plain", "there"), expected);
    }

    /**
     * The {@code AgentRunner} runs an agent without an event and gives the state the workflow ended with.
     *
     * @param base the root of the application
     */
    public static void theAgentRunnerRunsAnAgent(WebTarget base) {
        expect(get(base.path("/agent-suite/runner").queryParam("text", "go")), "COMPLETED GO");
        expect(get(base.path("/agent-suite/runner").queryParam("text", "stop")), "STOPPED nothing");
    }

    /**
     * The {@code AgentRunner} throws a {@code WorkflowFailedException} for a workflow that fails, with the exception of
     * the phase and the state of the workflow.
     *
     * @param base the root of the application
     */
    public static void theAgentRunnerReportsAFailedWorkflow(WebTarget base) {
        expect(get(base.path("/agent-suite/runner-failing").queryParam("text", "io")), "COMPLETED");
        expect(
                get(base.path("/agent-suite/runner-failing").queryParam("text", "state")),
                "failed FAILED IllegalStateException no luck");
    }

    /**
     * A Jakarta agent is a step of a LangChain4j sequence, whose output is the last value a phase returned.
     *
     * @param base the root of the application
     */
    public static void anAgentIsAStepOfASequence(WebTarget base) {
        expect(get(base.path("/agent-suite/sequence").queryParam("text", "go")), "GO");
        // A decision stopped the agent before a phase returned a text: the sequence has nothing to give
        expect(get(base.path("/agent-suite/sequence").queryParam("text", "stop")), "null");
    }

    /**
     * Every scenario of this class is a test of a runtime: a scenario added here and forgotten there is not run.
     *
     * @param tests the class of the tests of a runtime, whose test methods have the names of the scenarios
     */
    public static void everyScenarioIsATestOf(Class<?> tests) {
        Set<String> testNames = new TreeSet<>();
        for (Method method : tests.getMethods()) {
            testNames.add(method.getName());
        }
        Set<String> missing = new TreeSet<>();
        for (Method method : AgentSuiteTestHelper.class.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers())
                    && parameters.length > 0
                    && parameters[0] == WebTarget.class
                    && method.getReturnType() == void.class
                    && !testNames.contains(method.getName())) {
                missing.add(method.getName());
            }
        }
        if (!missing.isEmpty()) {
            throw new AssertionError(tests.getSimpleName() + " does not run the scenarios " + missing);
        }
    }

    /**
     * An asynchronous event triggers the agent, and the failure of its workflow completes the event exceptionally.
     *
     * @param base the root of the application
     */
    public static void anAsynchronousEventTriggersAnAgent(WebTarget base) {
        expect(get(base.path("/agent-suite/async").queryParam("text", "ink")), "async ink,action");
        expect(get(base.path("/agent-suite/async").queryParam("text", "bad")), "async bad,failed refused");
    }

    private static String fire(WebTarget base, String scenario, String text) {
        return get(base.path("/agent-suite/fire/" + scenario).queryParam("text", text));
    }

    /**
     * Asks the application.
     *
     * @param target what to get
     * @return the text of the answer
     */
    public static String get(WebTarget target) {
        try (Response response = target.request(MediaType.TEXT_PLAIN).get()) {
            String body = response.hasEntity() ? response.readEntity(String.class) : "";
            if (response.getStatus() != 200 && response.getStatus() != 204) {
                throw new AssertionError("Expected status 200 but got " + response.getStatus() + " from "
                        + target.getUri() + ": " + body);
            }
            return body;
        }
    }

    /**
     * Compares two texts.
     *
     * @param actual what the application answered
     * @param expected what it should have answered
     */
    public static void expect(String actual, String expected) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected <" + expected + "> but got <" + actual + ">");
        }
    }

    private static void expectInAnyOrder(String actual, String... expected) {
        List<String> entries = new ArrayList<>(Arrays.asList(actual.split(",")));
        List<String> wanted = new ArrayList<>(Arrays.asList(expected));
        Collections.sort(entries);
        Collections.sort(wanted);
        if (!entries.equals(wanted)) {
            throw new AssertionError("Expected " + wanted + " in any order but got <" + actual + ">");
        }
    }
}
