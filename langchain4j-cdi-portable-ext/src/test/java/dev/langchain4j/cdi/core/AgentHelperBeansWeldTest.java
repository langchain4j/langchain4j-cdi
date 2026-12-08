package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.core.portableextension.LangChain4JAIServicePortableExtension;
import jakarta.inject.Inject;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks that a normal-scoped bean, seen through its client proxy, works as the helper object of an agent. */
@ExtendWith(WeldJunit5Extension.class)
class AgentHelperBeansWeldTest {

    @Inject
    MyHelperLoopAgent loopAgent;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(
                    LangChain4JAIServicePortableExtension.class,
                    MyHelperLoopAgent.class,
                    MyLoopHelpers.class,
                    MyLoopLimit.class,
                    MyLoopCounter.class)
            .build();

    @Test
    void helperMethodsRunOnTheInjectedBean() {
        Assertions.assertEquals("stopped at 3 of 3", loopAgent.count(0));
    }
}
