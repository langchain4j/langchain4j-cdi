package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.enterprise.context.ApplicationScoped;

/** A bean with a qualifier that nothing injects: a phase of {@link QualifiedAgent} takes it as a parameter. */
@ApplicationScoped
@Urgent
public class UrgentDesk {

    /** Creates a new instance. */
    public UrgentDesk() {}

    /**
     * Stamps a text.
     *
     * @param text the text
     * @return the text, stamped
     */
    public String stamp(String text) {
        return text + " (urgent desk)";
    }
}
