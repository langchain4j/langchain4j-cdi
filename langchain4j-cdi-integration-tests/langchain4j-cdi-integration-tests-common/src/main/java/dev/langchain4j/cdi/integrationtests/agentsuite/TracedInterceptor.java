package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.annotation.Priority;
import jakarta.inject.Inject;
import jakarta.interceptor.AroundInvoke;
import jakarta.interceptor.Interceptor;
import jakarta.interceptor.InvocationContext;

/** Writes in the journal before and after the phases of {@link TracedAgent} it is bound to. */
@Traced
@Interceptor
@Priority(Interceptor.Priority.APPLICATION)
public class TracedInterceptor {

    @Inject
    AgentJournal journal;

    /** Creates a new instance. */
    public TracedInterceptor() {}

    @AroundInvoke
    Object trace(InvocationContext context) throws Exception {
        String id = null;
        for (Object parameter : context.getParameters()) {
            if (parameter instanceof TracedAgent.Request request) {
                id = request.id();
            }
        }
        if (id == null) {
            return context.proceed();
        }
        journal.add(id, "before " + context.getMethod().getName());
        try {
            return context.proceed();
        } finally {
            journal.add(id, "after " + context.getMethod().getName());
        }
    }
}
