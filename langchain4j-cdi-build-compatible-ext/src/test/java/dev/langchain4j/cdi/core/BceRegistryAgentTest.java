package dev.langchain4j.cdi.core;

import jakarta.inject.Inject;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks that an agent of the LangChain4j agents registry is registered as a bean and runs as a sub-agent. */
@ExtendWith(WeldJunit5Extension.class)
class BceRegistryAgentTest {

    @Inject
    MyRegistrySequenceAgent sequence;

    @Inject
    MyRegistryAgent registryAgent;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(MyRegistrySequenceAgent.class, MyRegistryAgent.class)
            .build();

    @Test
    void registryAgentIsInjectable() {
        Assertions.assertEquals("Agent[registeredCounter]", registryAgent.toString());
    }

    @Test
    void registryAgentRunsAsSubAgent() {
        Assertions.assertEquals(2, sequence.count(0));
    }
}
