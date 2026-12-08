package dev.langchain4j.cdi.core;

import dev.langchain4j.cdi.core.portableextension.LangChain4JAIServicePortableExtension;
import jakarta.inject.Inject;
import org.jboss.weld.junit5.WeldInitiator;
import org.jboss.weld.junit5.WeldJunit5Extension;
import org.jboss.weld.junit5.WeldSetup;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Checks that a normal-scoped bean with an {@code @Agent} method works as a non-AI sub-agent. */
@ExtendWith(WeldJunit5Extension.class)
class NonAiAgentBeanWeldTest {

    @Inject
    MyStepSequenceAgent sequence;

    @WeldSetup
    public WeldInitiator weld = WeldInitiator.from(
                    LangChain4JAIServicePortableExtension.class,
                    MyStepSequenceAgent.class,
                    MyStepAgent.class,
                    MyLoopLimit.class)
            .build();

    @Test
    void agentMethodRunsOnTheInjectedBean() {
        Assertions.assertEquals(3, sequence.run(0));
    }

    @Test
    void activationConditionOfTheBeanIsApplied() {
        Assertions.assertEquals(5, sequence.run(5));
    }
}
