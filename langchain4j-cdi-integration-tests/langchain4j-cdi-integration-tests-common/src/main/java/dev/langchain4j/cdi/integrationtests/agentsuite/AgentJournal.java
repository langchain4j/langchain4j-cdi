package dev.langchain4j.cdi.integrationtests.agentsuite;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** What the phases of the agents did, for each event: an event carries the id its entries are kept under. */
@ApplicationScoped
public class AgentJournal {

    private final Map<String, List<String>> entries = new ConcurrentHashMap<>();

    /** Creates a new instance. */
    public AgentJournal() {}

    /**
     * Adds an entry.
     *
     * @param id the id of the event
     * @param entry what happened, without a comma
     */
    public void add(String id, String entry) {
        entries.computeIfAbsent(id, key -> Collections.synchronizedList(new ArrayList<>()))
                .add(entry);
    }

    /**
     * Gives the entries of an event and forgets them.
     *
     * @param id the id of the event
     * @return the entries in order, separated by commas
     */
    public String take(String id) {
        List<String> taken = entries.remove(id);
        if (taken == null) {
            return "";
        }
        synchronized (taken) {
            return String.join(",", taken);
        }
    }
}
