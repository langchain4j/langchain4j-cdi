package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.core.buildcompatibleextension.Langchain4JAIServiceBuildCompatibleExtension;
import jakarta.inject.Inject;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/**
 * Checks that an agent registered by the build compatible extension uses the beans named by {@code helperNames} as its
 * helper objects.
 */
@ExtendWith(WeldJunit5Extension.class)
class BceAgentHelperBeansTest {

    @Inject
    MyHelperLoopAgent loopAgent;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(
                    MyHelperLoopAgent.class, MyLoopHelpers.class, MyLoopLimit.class, MyLoopCounter.class)
            .build();

    @Test
    void detectAgentInterface() {
        Assertions.assertTrue(Langchain4JAIServiceBuildCompatibleExtension.getDetectedAgentDeclaredInterfaces()
                .contains(MyHelperLoopAgent.class));
    }

    @Test
    void helperMethodsRunOnTheInjectedBean() {
        Assertions.assertEquals("stopped at 3 of 3", loopAgent.count(0));
    }
}
