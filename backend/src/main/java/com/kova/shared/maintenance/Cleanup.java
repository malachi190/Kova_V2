package com.kova.shared.maintenance;

import java.time.Instant;

/**
 * A module's nightly tidy-up of its own tables. Each module that keeps throwaway rows implements this;
 * {@link CleanupJob} runs them all at 03:00 Lagos time. Keeping the SQL in the owning module means no
 * module deletes another module's rows.
 */
public interface Cleanup {

    /** What this cleans, for the log. */
    String name();

    /** Deletes what is no longer needed as of {@code now}; returns how many rows went. */
    int clean(Instant now);
}
