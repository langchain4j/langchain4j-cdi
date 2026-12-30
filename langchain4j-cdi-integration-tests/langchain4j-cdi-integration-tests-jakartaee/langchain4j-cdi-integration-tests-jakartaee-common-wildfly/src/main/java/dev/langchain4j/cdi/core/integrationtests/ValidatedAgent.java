package dev.langchain4j.cdi.core.integrationtests;

import dev.langchain4j.cdi.integrationtests.agentsuite.AgentJournal;
import jakarta.ai.agent.Action;
import jakarta.ai.agent.Agent;
import jakarta.ai.agent.OnException;
import jakarta.ai.agent.Trigger;
import jakarta.ai.agent.WorkflowScoped;
import jakarta.enterprise.event.Observes;
import jakarta.inject.Inject;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

/**
 * An agent whose action has a constrained parameter: Jakarta Validation refuses the event before the action runs, and
 * the agent handles the violation. For the Jakarta EE servers only, which all have Jakarta Validation.
 */
@Agent
@WorkflowScoped
public class ValidatedAgent {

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
    public ValidatedAgent() {}

    @Trigger
    void start(@Observes Request request) {
        journal.add(request.id(), "trigger");
    }

    @Action
    void act(@Valid Request request) {
        journal.add(request.id(), "action");
    }

    @OnException
    void invalid(ConstraintViolationException failure, Request request) {
        // A server may validate the methods of its beans too: say who refused, the workflow engine comes first
        boolean engine = FailureOrigin.refusedByTheEngine(failure);
        journal.add(
                request.id(),
                "invalid " + failure.getConstraintViolations().size() + " refused by the "
                        + (engine ? "engine" : "server"));
    }
}
