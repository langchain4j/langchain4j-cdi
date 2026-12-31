package dev.langchain4j.cdi.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.agentic.declarative.Output;
import dev.langchain4j.cdi.core.portableextension.LangChain4JAIServicePortableExtension;
import dev.langchain4j.cdi.core.portableextension.LangChain4JPluginsPortableExtension;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;
import io.smallrye.config.inject.ConfigExtension;
import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.context.Dependent;
import jakarta.enterprise.context.RequestScoped;
import jakarta.enterprise.context.control.RequestContextController;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import java.util.concurrent.atomic.AtomicInteger;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Tests on Weld a request-scoped composed agent used as the sub-agent of an application-scoped one. */
@ExtendWith(WeldJunit5Extension.class)
class ComposedSubAgentWeldTest {

    @Dependent
    @Named("weldIncrement")
    public static class Increment {

        @Agent(outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    @Dependent
    @Named("weldProbe")
    public static class Probe {

        private static final AtomicInteger CREATED = new AtomicInteger();

        private final int id = CREATED.incrementAndGet();

        @Output
        public String output(@V("count") int count) {
            return count + " by " + id;
        }
    }

    // Neither sequence has a name: LangChain4j gives them the same one
    @RegisterSequenceAgent(
            scope = RequestScoped.class,
            subAgentNames = {"weldIncrement", "weldIncrement"},
            helperNames = {"weldProbe"},
            outputKey = "report")
    public interface RequestSequence {

        String run(@V("count") int count);
    }

    @RegisterSequenceAgent(
            subAgentNames = {
                "weldIncrement",
                "registeredAgent-dev.langchain4j.cdi.core.ComposedSubAgentWeldTest$RequestSequence"
            },
            outputKey = "report")
    public interface Caller {

        String run(@V("count") int count);
    }

    @WeldSetup
    WeldInitiator weld = WeldInitiator.of(
            LangChain4JAIServicePortableExtension.class,
            LangChain4JPluginsPortableExtension.class,
            ConfigExtension.class,
            Increment.class,
            Probe.class,
            RequestSequence.class,
            Caller.class);

    @Inject
    Caller caller;

    @Inject
    RequestContextController requests;

    @Test
    void requestScopedSubAgent_isTheOneOfEachRequestAndRunsAllItsSteps() {
        String first = runInRequest();
        String second = runInRequest();

        assertEquals("3", first.split(" by ")[0]);
        assertEquals("3", second.split(" by ")[0]);
        assertNotEquals(first, second);
        assertThrows(ContextNotActiveException.class, () -> caller.run(0));
    }

    @Test
    void callerIsCreatedOutsideOfARequest() {
        // toString() reaches the agent, so it creates it
        assertEquals("Sequential<Caller>", caller.toString());
        assertThrows(ContextNotActiveException.class, () -> caller.run(0));

        assertEquals("3", runInRequest().split(" by ")[0]);
    }

    private String runInRequest() {
        requests.activate();
        try {
            return caller.run(0);
        } finally {
            requests.deactivate();
        }
    }
}
