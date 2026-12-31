package dev.langchain4j.cdi.integrationtests.agentscope;

import dev.langchain4j.agentic.observability.AgentListener;
import dev.langchain4j.agentic.scope.AgenticScope;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Named;
import java.util.concurrent.atomic.AtomicInteger;

/** Agent listener counting the agentic scopes that were created and not destroyed yet. */
@ApplicationScoped
@Named("openScopes")
public class OpenScopes implements AgentListener {

    private final AtomicInteger open = new AtomicInteger();

    /** Creates a new instance. */
    public OpenScopes() {}

    @Override
    public void afterAgenticScopeCreated(AgenticScope agenticScope) {
        open.incrementAndGet();
    }

    @Override
    public void beforeAgenticScopeDestroyed(AgenticScope agenticScope) {
        open.decrementAndGet();
    }

    /** @return the number of agentic scopes alive */
    public int count() {
        return open.get();
    }
}
