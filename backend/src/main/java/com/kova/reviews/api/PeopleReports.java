package com.kova.reviews.api;

import com.kova.reviews.domain.PersonReportReason;
import com.kova.reviews.domain.ReportContext;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Lets other modules (chat) file a report about a person. */
public interface PeopleReports {

    /** Does nothing if this reporter already has an open report about the same person in the same place. */
    void report(UUID reporterId, UUID subjectId, ReportContext context, UUID contextId, PersonReportReason reason, @Nullable String note);
}
