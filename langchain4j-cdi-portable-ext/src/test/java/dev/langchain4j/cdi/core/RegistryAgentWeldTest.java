package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.core.portableextension.LangChain4JAIServicePortableExtension;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks that an agent of the LangChain4j agents registry is registered as a bean and runs as a sub-agent. */
@ExtendWith(WeldJunit5Extension.class)
class RegistryAgentWeldTest {

    @Inject
    MyRegistrySequenceAgent sequence;

    @Inject
    @Named("counterFromRegistry")
    MyRegistryAgent registryAgent;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(
                    LangChain4JAIServicePortableExtension.class, MyRegistrySequenceAgent.class, MyRegistryAgent.class)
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
