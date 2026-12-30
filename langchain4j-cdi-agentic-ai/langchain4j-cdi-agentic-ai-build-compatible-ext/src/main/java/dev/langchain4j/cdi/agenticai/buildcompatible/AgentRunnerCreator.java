package dev.langchain4j.cdi.agenticai.buildcompatible;

import dev.langchain4j.cdi.agenticai.AgentRunner;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowEngine;
import jakarta.enterprise.event.Startup;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.build.compatible.spi.Parameters;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanCreator;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanDisposer;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticObserver;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.enterprise.inject.spi.EventContext;

/**
 * Creates the workflow engine of the application when it runs, and makes the agents found when the application was
 * built known to it. The engine is the {@link AgentRunner} bean.
 */
public class AgentRunnerCreator implements SyntheticBeanCreator<AgentRunner> {

    /** The parameter that holds the classes of the agents. */
    static final String AGENT_CLASSES = "agentClasses";

    /** Creates a new instance. */
    public AgentRunnerCreator() {}

    @Override
    public AgentRunner create(Instance<Object> lookup, Parameters params) {
        WorkflowEngine engine =
                new WorkflowEngine(lookup.select(BeanManager.class).get());
        Class<?>[] agentClasses = params.get(AGENT_CLASSES, Class[].class);
        for (Class<?> agentClass : agentClasses == null ? new Class<?>[0] : agentClasses) {
            try {
                engine.register(agentClass);
            } catch (IllegalStateException | LinkageError e) {
                engine.close();
                // It was a valid agent with an enabled bean when the application was built: the application does not
                // start without it
                throw new IllegalStateException(
                        "Jakarta Agentic AI: agent " + agentClass.getName()
                                + " was valid when the application was built and cannot be registered now that it"
                                + " runs: " + e.getMessage(),
                        e);
            }
        }
        return engine;
    }

    /**
     * The engine of the application, by the name of its bean: an application may have another {@code AgentRunner}.
     *
     * @param beanManager the container
     * @return the engine
     */
    static AgentRunner engine(BeanManager beanManager) {
        Bean<?> bean = beanManager.resolve(beanManager.getBeans(WorkflowEngine.AGENT_RUNNER_BEAN_NAME));
        if (bean == null) {
            throw new IllegalStateException("Jakarta Agentic AI: no bean is named "
                    + WorkflowEngine.AGENT_RUNNER_BEAN_NAME + ", the workflow engine of LangChain4j CDI");
        }
        return (AgentRunner)
                beanManager.getReference(bean, AgentRunner.class, beanManager.createCreationalContext(bean));
    }

    /**
     * Creates the engine when the application starts rather than with the first event, so that an agent that cannot be
     * triggered is reported then.
     */
    public static class AtStartup implements SyntheticObserver<Startup> {

        /** Creates a new instance. */
        public AtStartup() {}

        @Override
        public void observe(EventContext<Startup> event, Parameters params) {
            engine(CDI.current().getBeanManager());
        }
    }

    /** Closes the engine with the application. */
    public static class Disposer implements SyntheticBeanDisposer<AgentRunner> {

        /** Creates a new instance. */
        public Disposer() {}

        @Override
        public void dispose(AgentRunner instance, Instance<Object> lookup, Parameters params) {
            if (instance instanceof WorkflowEngine engine) {
                engine.close();
            }
        }
    }
}
