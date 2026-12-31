package dev.langchain4j.cdi.core.buildcompatibleextension;

import dev.langchain4j.cdi.agent.CommonAgentCreator;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.build.compatible.spi.Parameters;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanDisposer;

/** Synthetic bean disposer that deletes the agentic scope bound to a destroyed agent bean instance. */
public class AIAgentDisposer implements SyntheticBeanDisposer<Object> {

    /** Creates a new {@code AIAgentDisposer}. */
    public AIAgentDisposer() {}

    @Override
    public void dispose(Object instance, Instance<Object> lookup, Parameters params) {
        CommonAgentCreator.destroy(
                params.get(Langchain4JAIServiceBuildCompatibleExtension.PARAM_AGENT_INTERFACE_CLASS, Class.class),
                instance);
    }
}
