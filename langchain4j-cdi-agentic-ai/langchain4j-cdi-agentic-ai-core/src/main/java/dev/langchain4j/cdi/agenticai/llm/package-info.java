/**
 * The {@code jakarta.ai.agent.LargeLanguageModel} of this implementation, on top of a LangChain4j chat model.
 *
 * <p>Internal: shared with the two CDI extensions only, and free to change. What an application can rely on is
 * {@code LargeLanguageModel.unwrap(ChatModel.class)}, which gives the LangChain4j chat model the queries are sent to.
 */
package dev.langchain4j.cdi.agenticai.llm;
