package com.sbn.trace;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pure logic of the lot page's checks: merging runs from several subjects and deciding which flags are still open. */
final class LotChecks {

    /** A place rule runs are stored against: a type, an id and the factory they belong to. */
    record Subject(String type, UUID id, UUID factoryId) { }

    record FlagView(String code, String severity) { }

    record CheckRow(UUID traceId, String ruleCode, String subjectType, UUID subjectId, int profileVersion,
                    Instant deviceTime, Instant serverReceivedAt, Object inputs, Object metrics, List<FlagView> flags) { }

    record OpenFlag(String code, String severity, String ruleCode, UUID traceId, String subjectType) { }

    private static final Comparator<CheckRow> NEWEST_FIRST = Comparator
            .comparing(CheckRow::serverReceivedAt, Comparator.nullsFirst(Comparator.<Instant>naturalOrder()))
            .thenComparing(CheckRow::deviceTime, Comparator.nullsFirst(Comparator.<Instant>naturalOrder()))
            .reversed();

    private LotChecks() { }

    /** Merges per-subject lists newest first, keeps each trace id once, and cuts to {@code limit}. */
    static List<CheckRow> merge(List<List<CheckRow>> perSubject, int limit) {
        List<CheckRow> all = new ArrayList<>();
        for (List<CheckRow> rows : perSubject) all.addAll(rows);
        all.sort(NEWEST_FIRST);
        Set<UUID> seen = new LinkedHashSet<>();
        List<CheckRow> out = new ArrayList<>();
        for (CheckRow r : all) {
            if (out.size() >= limit) break;
            if (seen.add(r.traceId())) out.add(r);
        }
        return out;
    }

    /** Flags of the newest run per (rule, subject type, subject), BLOCK first, then WARN, INFO, others; ties by code. */
    static List<OpenFlag> openFlags(List<CheckRow> rows) {
        Map<String, CheckRow> latest = new LinkedHashMap<>();
        for (CheckRow r : rows) {
            String key = r.ruleCode() + "|" + r.subjectType() + "|" + r.subjectId();
            CheckRow current = latest.get(key);
            if (current == null || NEWEST_FIRST.compare(r, current) < 0) latest.put(key, r);
        }
        List<OpenFlag> out = new ArrayList<>();
        for (CheckRow r : latest.values()) {
            for (FlagView f : r.flags()) out.add(new OpenFlag(f.code(), f.severity(), r.ruleCode(), r.traceId(), r.subjectType()));
        }
        out.sort(Comparator.comparingInt((OpenFlag f) -> rank(f.severity())).thenComparing(OpenFlag::code));
        return out;
    }

    private static int rank(String severity) {
        return switch (severity == null ? "" : severity) {
            case "BLOCK" -> 0;
            case "WARN" -> 1;
            case "INFO" -> 2;
            default -> 3;
        };
    }
}
