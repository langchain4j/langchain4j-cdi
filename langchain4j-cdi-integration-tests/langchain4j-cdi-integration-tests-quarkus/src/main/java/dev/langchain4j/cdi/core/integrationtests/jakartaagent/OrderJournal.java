package dev.langchain4j.cdi.core.integrationtests.jakartaagent;

import jakarta.enterprise.context.ApplicationScoped;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What the phases of {@link OrderAgent} did, in order. */
@ApplicationScoped
public class OrderJournal {

    private final List<String> entries = Collections.synchronizedList(new ArrayList<>());

    /** Creates a new instance. */
    public OrderJournal() {}

    /**
     * Adds an entry.
     *
     * @param entry what happened
     */
    public void add(String entry) {
        entries.add(entry);
    }

    /**
     * Gives the entries and forgets them.
     *
     * @return the entries, separated by commas
     */
    public String drain() {
        synchronized (entries) {
            String all = String.join(",", entries);
            entries.clear();
            return all;
        }
    }
}
