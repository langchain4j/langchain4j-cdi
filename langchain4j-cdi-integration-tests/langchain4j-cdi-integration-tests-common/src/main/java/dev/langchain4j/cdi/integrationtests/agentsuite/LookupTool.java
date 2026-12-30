package dev.langchain4j.cdi.integrationtests.agentsuite;

import dev.langchain4j.agent.tool.Tool;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/** The tool of {@link ToolAgent}: a bean that nothing injects, with a bean of its own. */
@ApplicationScoped
public class LookupTool {

    @Inject
    TicketOffice office;

    /** Creates a new instance. */
    public LookupTool() {}

    /**
     * Looks a ticket up.
     *
     * @param reference the reference of the ticket
     * @return its state
     */
    @Tool("Looks a ticket up by its reference")
    public String lookup(String reference) {
        return "ticket " + reference + " is open at " + office.name();
    }
}
