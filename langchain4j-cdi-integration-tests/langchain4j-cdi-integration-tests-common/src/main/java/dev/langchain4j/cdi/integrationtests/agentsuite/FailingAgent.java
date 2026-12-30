package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import java.io.FileNotFoundException;
import java.io.IOException;

/**
 * An action that throws what the text of the event names. Two handlers, one for a subclass of the exception of the
 * other; nothing handles an {@code IllegalStateException}.
 */
@Agent
@WorkflowScoped
public class FailingAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text {@code missing}, {@code io} or {@code state} for an exception
     */
    public record Request(String id, String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public FailingAgent() {}

    @Trigger
    void start(@Observes Request request) {
        journal.add(request.id(), "trigger");
    }

    @Action(order = 1)
    void risky(Request request) throws IOException {
        switch (request.text()) {
            case "missing" -> throw new FileNotFoundException("no file");
            case "io" -> throw new IOException("no disk");
            case "state" -> throw new IllegalStateException("no luck");
            default -> journal.add(request.id(), "risky");
        }
    }

    @Action(order = 2)
    void after(Request request) {
        journal.add(request.id(), "after");
    }

    @OnException
    void io(IOException failure, Request request) {
        journal.add(request.id(), "io handler " + failure.getMessage());
    }

    @OnException
    void missing(FileNotFoundException failure, Request request) {
        journal.add(request.id(), "missing handler " + failure.getMessage());
    }
}
