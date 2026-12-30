/**
 * Runtime of the Jakarta Agentic AI implementation of LangChain4j CDI: the metadata of the agents, the workflow engine
 * and its CDI context, and the {@code LargeLanguageModel} facade over a LangChain4j chat model.
 *
 * <p>Declared as an {@code open module} so the CDI container can reflectively access the context and the beans.
 */
// "module": the two extension modules the internal packages are exported to are built after this one
@SuppressWarnings("module")
open module dev.langchain4j.cdi.agenticai {
    requires transitive jakarta.cdi;
    requires transitive jakarta.ai.agent;
    requires transitive dev.langchain4j.cdi.core;
    requires jakarta.annotation;
    // The LargeLanguageModel contract is defined in terms of JSON Binding: parameters and typed results
    requires jakarta.json.bind;
    // The parameters of the workflow methods are validated when the application has Jakarta Validation
    requires static jakarta.validation;
    requires java.logging;
    // Only for the bridge that runs a Jakarta agent as a sub-agent of a LangChain4j topology
    requires static langchain4j.agentic;

    exports dev.langchain4j.cdi.agenticai;
    // Internal: shared with the two CDI extensions only, see the package documentation
    exports dev.langchain4j.cdi.agenticai.llm to
            dev.langchain4j.cdi.agenticai.portable,
            dev.langchain4j.cdi.agenticai.buildcompatible;
    exports dev.langchain4j.cdi.agenticai.metadata to
            dev.langchain4j.cdi.agenticai.portable,
            dev.langchain4j.cdi.agenticai.buildcompatible;
    exports dev.langchain4j.cdi.agenticai.workflow to
            dev.langchain4j.cdi.agenticai.portable,
            dev.langchain4j.cdi.agenticai.buildcompatible;

    provides dev.langchain4j.cdi.agent.spi.SubAgentExecutorProvider with
            dev.langchain4j.cdi.agenticai.workflow.JakartaAgentSubAgentProvider;
}
