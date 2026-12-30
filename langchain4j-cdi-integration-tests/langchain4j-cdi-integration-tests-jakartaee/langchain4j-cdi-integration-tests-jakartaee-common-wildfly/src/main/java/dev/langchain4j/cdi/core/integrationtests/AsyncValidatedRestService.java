package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentJournal;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Event;
import jakarta.enterprise.event.NotificationOptions;
import jakarta.inject.Inject;
import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.naming.InitialContext;
import javax.naming.NamingException;

/** Starts {@link AsyncValidatedAgent}. */
@Path("/agent-suite-ee")
@ApplicationScoped
@Produces(MediaType.TEXT_PLAIN)
public class AsyncValidatedRestService {

    @Inject
    Event<AsyncValidatedAgent.Request> requests;

    @Inject
    AgentJournal journal;

    /** Long enough for the first workflow of a server, which also creates its validator. */
    private static final int WAIT_SECONDS = 30;

    /** A chain of causes is not followed further. */
    private static final int MAX_CAUSES = 20;

    /** Creates a new instance. */
    public AsyncValidatedRestService() {}

    /**
     * Fires the asynchronous event of the agent and waits for its workflow.
     *
     * @param text the text of the event
     * @param executor {@code managed} to notify the agent on a thread of the managed executor of the server, anything
     *     else for the thread the container chooses
     * @return the entries of the journal, then {@code failed}, what failed and where when the workflow did, or
     *     {@code not ended} when it took too long
     * @throws InterruptedException when the wait is interrupted
     * @throws NamingException when the server has no managed executor
     */
    @GET
    @Path("/async-validated")
    public String asyncValidated(
            @QueryParam("text") @DefaultValue("") String text,
            @QueryParam("executor") @DefaultValue("container") String executor)
            throws InterruptedException, NamingException {
        String id = UUID.randomUUID().toString();
        AsyncValidatedAgent.Request request = new AsyncValidatedAgent.Request(id, text);
        try {
            ("managed".equals(executor)
                            ? requests.fireAsync(request, NotificationOptions.ofExecutor(managedExecutor()))
                            : requests.fireAsync(request))
                    .toCompletableFuture()
                    .get(WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            Throwable root = e;
            for (int depth = 0; depth < MAX_CAUSES && root.getCause() != null; depth++) {
                root = root.getCause();
            }
            // With where it comes from: the validator of a server may not work on this thread
            journal.add(id, "failed " + (root + " at " + FailureOrigin.of(root)).replace(',', ';'));
        } catch (TimeoutException e) {
            journal.add(id, "not ended after " + WAIT_SECONDS + " seconds");
        }
        return journal.take(id);
    }

    /**
     * Looked up, and not injected: a server without Jakarta Concurrency still loads this class.
     *
     * @return the executor of the server, whose threads have the context of the application
     */
    private static Executor managedExecutor() throws NamingException {
        return (Executor) new InitialContext().lookup("java:comp/DefaultManagedExecutorService");
    }
}
