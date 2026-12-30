package dev.langchain4j.cdi.integrationtests.agentsuite;

/** What {@link ModelAgent} asks the model for: read from the JSON of the answer. */
public class Triage {

    /** The team that takes the request. */
    public String team;

    /** How soon. */
    public int priority;

    /** Creates a new instance. */
    public Triage() {}
}
