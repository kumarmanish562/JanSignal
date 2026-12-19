package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.reconciliation.domain.FieldDifference;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class OperationalComparisonService {

    private OperationalComparisonService() {
    }

    public static List<FieldDifference> compare(
            CurrentPublicationItem current,
            Announcement candidateAggregate,
            AnnouncementVersion candidate) {
        if (candidate == null) {
            return List.of();
        }
        String candSubjectType = candidateAggregate != null ? candidateAggregate.subjectReference().subjectType() : null;
        String candSubjectId = candidateAggregate != null ? candidateAggregate.subjectReference().subjectIdentifier() : null;
        String candOccKey = candidateAggregate != null ? candidateAggregate.subjectReference().occurrenceKey() : null;
        String candCategory = candidateAggregate != null ? candidateAggregate.category().name() : null;

        List<FieldDifference> diffs = new ArrayList<>();
        if (current == null) {
            addField(diffs, "subjectType", null, candSubjectType, false);
            addField(diffs, "subjectIdentifier", null, candSubjectId, false);
            addField(diffs, "occurrenceKey", null, candOccKey, false);
            addField(diffs, "category", null, candCategory, true);
            addField(diffs, "location", null, candidate.content().location(), true);
            addField(diffs, "scheduledTime", null, candidate.content().scheduledTime(), true);
            addField(diffs, "priority", null, candidate.content().priority().name(), true);
            addField(diffs, "requiredAction", null, candidate.content().requiredAction(), true);
            addField(diffs, "title", null, candidate.content().title(), false);
            addField(diffs, "message", null, candidate.content().message(), true);
            return diffs;
        }

        String curSubjectType = current.getSubjectReference() != null ? current.getSubjectReference().getSubjectType() : null;
        String curSubjectId = current.getSubjectReference() != null ? current.getSubjectReference().getSubjectIdentifier() : null;
        String curOccKey = current.getSubjectReference() != null ? current.getSubjectReference().getOccurrenceKey() : null;

        addField(diffs, "subjectType", curSubjectType, candSubjectType, false);
        addField(diffs, "subjectIdentifier", curSubjectId, candSubjectId, false);
        addField(diffs, "occurrenceKey", curOccKey, candOccKey, false);
        addField(diffs, "category", current.getCategory(), candCategory, true);
        addField(diffs, "location", current.getLocation(), candidate.content().location(), true);
        addField(diffs, "scheduledTime", current.getScheduledTime(), candidate.content().scheduledTime(), true);
        addField(diffs, "priority", current.getPriority(), candidate.content().priority().name(), true);
        addField(diffs, "requiredAction", current.getRequiredAction(), candidate.content().requiredAction(), true);
        addField(diffs, "title", current.getTitle(), candidate.content().title(), false);
        addField(diffs, "message", current.getMessage(), candidate.content().message(), true);
        return diffs;
    }

    private static void addField(
            List<FieldDifference> diffs,
            String field,
            String currentVal,
            String candidateVal,
            boolean reviewOnDiff) {
        String a = normalize(currentVal);
        String b = normalize(candidateVal);
        String diffType;
        if (Objects.equals(a, b)) {
            diffType = "UNCHANGED";
        } else if (a == null) {
            diffType = "ADDED";
        } else if (b == null) {
            diffType = "REMOVED";
        } else {
            diffType = "CHANGED";
        }
        boolean requiresReview = reviewOnDiff && !"UNCHANGED".equals(diffType);
        diffs.add(new FieldDifference(field, a, b, diffType, requiresReview));
    }

    private static String normalize(String v) {
        if (v == null) {
            return null;
        }
        String trimmed = v.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
