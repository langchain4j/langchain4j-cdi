package dev.langchain4j.cdi.agent;

import static dev.langchain4j.cdi.agent.TestLookup.bind;
import static dev.langchain4j.cdi.agent.TestLookup.lookup;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.langchain4j.agentic.Agent;
import dev.langchain4j.cdi.spi.RegisterSequenceAgent;
import dev.langchain4j.cdi.spi.RegisterSimpleAgent;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.service.UserMessage;
import dev.langchain4j.service.V;
import jakarta.enterprise.inject.Instance;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** Tests that {@code summarizedContext} is reported when the agent cannot use it. */
class AgentSummarizedContextTest {

    public static class Counter {

        @Agent(outputKey = "count")
        public int increment(@V("count") int count) {
            return count + 1;
        }
    }

    @SuppressWarnings({"CdiManagedBeanInconsistencyInspection", "deprecation"})
    @RegisterSequenceAgent(
            subAgentNames = {"counter"},
            summarizedContext = {"counter"})
    interface SummarizingSequence {

        int count(@V("count") int count);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(summarizedContext = {"researcher"})
    interface SummarizingAiService {

        @UserMessage("Write about {{topic}}")
        String write(@V("topic") String topic);
    }

    @SuppressWarnings("CdiManagedBeanInconsistencyInspection")
    @RegisterSimpleAgent(summarizedContext = {"researcher"})
    interface SummarizingAgent {

        @Agent
        @UserMessage("Write about {{topic}}")
        String write(@V("topic") String topic);
    }

    @Test
    void composedAgent_warnsThatSummarizedContextIsIgnored() {
        Instance<Object> lookup = lookup();
        bind(lookup, "counter", new Counter());

        List<LogRecord> records = captureLogs(() -> CommonAgentCreator.create(lookup, SummarizingSequence.class));

        assertTrue(hasSummarizedContextWarning(records));
    }

    @Test
    void simpleAgentWithoutAgentMethod_warnsThatSummarizedContextIsIgnored() {
        Instance<Object> lookup = lookupWithChatModel();

        List<LogRecord> records = captureLogs(() -> CommonAgentCreator.create(lookup, SummarizingAiService.class));

        assertTrue(hasSummarizedContextWarning(records));
    }

    @Test
    void simpleAgentWithAgentMethod_usesSummarizedContextWithoutWarning() {
        Instance<Object> lookup = lookupWithChatModel();

        List<LogRecord> records = captureLogs(() -> CommonAgentCreator.create(lookup, SummarizingAgent.class));

        assertFalse(hasSummarizedContextWarning(records));
    }

    @SuppressWarnings("unchecked")
    private static Instance<Object> lookupWithChatModel() {
        Instance<Object> lookup = lookup();
        Instance<ChatModel> chatModel = mock(Instance.class);
        when(chatModel.isResolvable()).thenReturn(true);
        when(chatModel.get()).thenReturn(mock(ChatModel.class));
        doReturn(chatModel).when(lookup).select(ChatModel.class);
        return lookup;
    }

    private static boolean hasSummarizedContextWarning(List<LogRecord> records) {
        return records.stream()
                .anyMatch(r ->
                        r.getLevel() == Level.WARNING && r.getMessage().startsWith("summarizedContext is ignored"));
    }

    private static List<LogRecord> captureLogs(Runnable action) {
        Logger logger = Logger.getLogger(CommonAgentCreator.class.getName());
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {}

            @Override
            public void close() {}
        };
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
        }
        return records;
    }
}
