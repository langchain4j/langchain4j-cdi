package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.langchain4j.agentic.internal.InternalAgent;
import dev.langchain4j.cdi.spi.RegisterRegistryAgent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.Test;

/** Tests {@link RegisterRegistryAgent}: an agent taken from the LangChain4j agents registry. */
class RegistryAgentTest {

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterRegistryAgent(name = "counter", registryName = "registeredCounter")
    interface CounterFromRegistry {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterRegistryAgent(registryName = "unknownAgent")
    interface UnknownFromRegistry {}

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSequenceAgent(
            subAgentNames = {"counter", "counter"},
            outputKey = "count")
    interface CountingSequence {

        int count(@V("count") int count);
    }

    @Test
    void registryAgent_runsAsSubAgent() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", CommonAgentCreator.create(lookup, CounterFromRegistry.class));

        CountingSequence sequence = CommonAgentCreator.create(lookup, CountingSequence.class);

        assertEquals(2, sequence.count(0));
    }

    @Test
    void registryAgent_exposesTheAgentOfTheRegistry() {
        CounterFromRegistry agent = CommonAgentCreator.create(lookup(), CounterFromRegistry.class);

        assertInstanceOf(InternalAgent.class, agent);
        assertEquals("registeredCounter", ((InternalAgent) agent).name());
        assertEquals("count", ((InternalAgent) agent).outputKey());
        assertEquals("Agent[registeredCounter]", agent.toString());
    }

    @Test
    void unknownRegistryName_failsCreation() {
        Instance<Object> lookup = lookup();

        IllegalArgumentException e = assertThrows(
                IllegalArgumentException.class, () -> CommonAgentCreator.create(lookup, UnknownFromRegistry.class));
        assertTrue(e.getMessage().contains("unknownAgent"));
    }

    @Test
    void registryAgentIsRecognizedAsAgentInterface() {
        assertTrue(AgentAnnotationMeta.isAgentInterface(CounterFromRegistry.class));
        assertEquals(
                "counter", AgentAnnotationMeta.detect(CounterFromRegistry.class).name());
    }
}
