package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentJournal;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.ObservesAsync;
import jakarta.inject.Inject;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * {@link ValidatedAgent} with an asynchronous trigger: its workflow runs on a thread of the container that may not have
 * the context of the application, which the validator of a server may need.
 */
@Agent
@WorkflowScoped
public class AsyncValidatedAgent {

    /**
     * The event that starts the workflow.
     *
     * @param id the id the journal keeps the entries under
     * @param text not blank, for the action to take it
     */
    public record Request(String id, @NotBlank String text) {}

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public AsyncValidatedAgent() {}

    @Trigger
    void start(@ObservesAsync Request request) {
        journal.add(request.id(), "trigger");
    }

    @Action
    void act(@Valid Request request) {
        journal.add(request.id(), "action");
    }

    @OnException
    void invalid(ConstraintViolationException failure, Request request) {
        journal.add(
                request.id(),
                "invalid " + failure.getConstraintViolations().size() + " refused by the "
                        + (FailureOrigin.refusedByTheEngine(failure) ? "engine" : "server"));
    }
}
