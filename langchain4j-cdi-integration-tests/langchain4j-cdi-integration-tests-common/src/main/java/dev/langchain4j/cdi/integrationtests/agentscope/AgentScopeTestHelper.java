package dev.langchain4j.cdi.integrationtests.agentscope;

import jakarta.ws.rs.client.WebTarget;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import java.util.concurrent.TimeUnit;

/**
 * The checks shared by the tests of the runtimes. Each takes the target of the root of the application and throws an
 * {@code AssertionError} when the application did not do what is expected.
 */
public final class AgentScopeTestHelper {

    private static final long DESTRUCTION_TIMEOUT_NANOS = TimeUnit.SECONDS.toNanos(10);

    /** Two visits counted in one agentic scope, and two exchanges of two messages. */
    private static final String ONE_SCOPE = "1,2,1,4";

    private AgentScopeTestHelper() {}

    /**
     * The agentic scope of a request-scoped agent and the chat memory of its sub-agent live as long as the request.
     *
     * @param base the root of the application
     */
    public static void agenticScopeLivesAsLongAsTheRequest(WebTarget base) {
        livesAsLongAsTheRequest(base, "direct", ONE_SCOPE);
    }

    /**
     * The same when the sub-agent with a chat memory belongs to a composed sub-agent.
     *
     * @param base the root of the application
     */
    public static void chatMemoryOfANestedSubAgentLivesAsLongAsTheRequest(WebTarget base) {
        livesAsLongAsTheRequest(base, "nested", ONE_SCOPE);
    }

    /**
     * An application-scoped agent gets a new agentic scope for each invocation, whatever the scope of its sub-agent,
     * and it can run it in later requests.
     *
     * @param base the root of the application
     */
    public static void anApplicationScopedCallerOfARequestScopedAgentStartsAfresh(WebTarget base) {
        livesAsLongAsTheRequest(base, "shared-caller", "1,1,0,0");
    }

    /**
     * Request-scoped sub-agents of a request-scoped agent work on its agentic scope.
     *
     * @param base the root of the application
     */
    public static void requestScopedSubAgentsWorkOnTheScopeOfTheirCaller(WebTarget base) {
        livesAsLongAsTheRequest(base, "request-caller", ONE_SCOPE);
    }

    /**
     * A dependent sub-agent of a request-scoped agent works on its agentic scope.
     *
     * @param base the root of the application
     */
    public static void aDependentSubAgentWorksOnTheScopeOfItsCaller(WebTarget base) {
        livesAsLongAsTheRequest(base, "dependent-caller", ONE_SCOPE);
    }

    /**
     * The agentic scope of an agent called directly is not the one it works on as the sub-agent of an
     * application-scoped agent.
     *
     * @param base the root of the application
     */
    public static void anAgentCalledDirectlyAndByASharedAgentKeepsItsOwnScope(WebTarget base) {
        livesAsLongAsTheRequest(base, "direct-and-shared", "1,1,2,1,1,0");
    }

    /**
     * The same when it runs as a sub-agent first.
     *
     * @param base the root of the application
     */
    public static void anAgentCalledByASharedAgentThenDirectlyKeepsItsOwnScope(WebTarget base) {
        livesAsLongAsTheRequest(base, "shared-and-direct", "1,1,1,2,1,0");
    }

    /**
     * The same when its caller is request-scoped: each has an agentic scope.
     *
     * @param base the root of the application
     */
    public static void anAgentCalledDirectlyAndByARequestScopedAgentKeepsItsOwnScope(WebTarget base) {
        livesAsLongAsTheRequest(base, "direct-and-request", "1,1,2,2,2,4");
    }

    private static void livesAsLongAsTheRequest(WebTarget base, String agent, String expected) {
        for (int request = 0; request < 2; request++) {
            expect(expected, get(base, agent));
            awaitState(base, "0,0");
        }
    }

    /**
     * Waits for the application to hold the given agentic scopes and messages: a response may reach the client before
     * the server has destroyed the context of the request.
     *
     * @param base the root of the application
     * @param expected the number of agentic scopes, and of messages in the chat memories
     */
    public static void awaitState(WebTarget base, String expected) {
        long deadline = System.nanoTime() + DESTRUCTION_TIMEOUT_NANOS;
        String state = get(base, "state");
        while (!expected.equals(state) && System.nanoTime() < deadline) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            state = get(base, "state");
        }
        expect(expected, state);
    }

    private static String get(WebTarget base, String path) {
        try (Response response =
                base.path("agent-scope/" + path).request(MediaType.TEXT_PLAIN).get()) {
            String body = response.readEntity(String.class);
            if (response.getStatus() != 200) {
                throw new AssertionError("Status " + response.getStatus() + " from " + path + ": " + body);
            }
            return body;
        }
    }

    private static void expect(String expected, String actual) {
        if (!expected.equals(actual)) {
            throw new AssertionError("Expected " + expected + " but got " + actual);
        }
    }
}
