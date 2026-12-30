package dev.langchain4j.cdi.agenticai.metadata;

/** The kinds of workflow method an agent class declares. */
public enum Phase {
    /** The method annotated with {@code @Trigger}: the entry point of the workflow. */
    TRIGGER,
    /** A method annotated with {@code @Decision}: decides whether the workflow goes on. */
    DECISION,
    /** A method annotated with {@code @Action}: does the work. */
    ACTION,
    /** The method annotated with {@code @Outcome}: runs last, when the workflow was not stopped. */
    OUTCOME,
    /** A method annotated with {@code @OnException}: handles an exception thrown by another phase. */
    EXCEPTION_HANDLER
}
