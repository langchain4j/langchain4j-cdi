package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.enterprise.context.ApplicationScoped;

/** A bean {@link LookupTool} injects: the tool the model calls is the bean, not an object made for the occasion. */
@ApplicationScoped
public class TicketOffice {

    /** Creates a new instance. */
    public TicketOffice() {}

    /**
     * Says where the tickets are kept.
     *
     * @return the name of the office
     */
    public String name() {
        return "the front office";
    }
}
