package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.enterprise.context.ApplicationScoped;

/** A bean that nothing injects: a phase of {@link ToolAgent} takes it as a parameter. */
@ApplicationScoped
public class Clerk {

    /** Creates a new instance. */
    public Clerk() {}

    /**
     * Signs an answer.
     *
     * @param answer the answer
     * @return the answer, signed
     */
    public String sign(String answer) {
        return answer + " (signed)";
    }
}
