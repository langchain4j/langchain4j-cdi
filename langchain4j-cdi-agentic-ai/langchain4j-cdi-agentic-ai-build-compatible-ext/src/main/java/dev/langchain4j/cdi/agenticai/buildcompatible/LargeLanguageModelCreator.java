package dev.langchain4j.cdi.agenticai.buildcompatible;

import dev.langchain4j.cdi.agenticai.llm.LangChain4jLargeLanguageModel;
import dev.langchain4j.cdi.agenticai.workflow.WorkflowConversationSource;
import jakarta.ai.agent.LargeLanguageModel;
import jakarta.enterprise.inject.Instance;
import jakarta.enterprise.inject.build.compatible.spi.Parameters;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanCreator;
import jakarta.enterprise.inject.build.compatible.spi.SyntheticBeanDisposer;

/** Creates the {@code LargeLanguageModel} of this implementation, on top of the LangChain4j chat model beans. */
public class LargeLanguageModelCreator implements SyntheticBeanCreator<LargeLanguageModel> {

    /** Creates a new instance. */
    public LargeLanguageModelCreator() {}

    @Override
    public LargeLanguageModel create(Instance<Object> lookup, Parameters params) {
        // The lookup is kept: the chat model, the tools and the other beans are resolved at the first query
        return new LangChain4jLargeLanguageModel(lookup, new WorkflowConversationSource()).asBeanInstance();
    }

    /** Releases what the model holds. */
    public static class Disposer implements SyntheticBeanDisposer<LargeLanguageModel> {

        /** Creates a new instance. */
        public Disposer() {}

        @Override
        public void dispose(LargeLanguageModel instance, Instance<Object> lookup, Parameters params) {
            instance.unwrap(LangChain4jLargeLanguageModel.class).close();
        }
    }
}
