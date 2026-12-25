package io.casehub.fsitrading.app.compliance;

import io.casehub.ras.api.*;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

@DefaultBean
@ApplicationScoped
public class FsiInMemoryOutcomeLedger implements OutcomeLedger {

    private final List<OutcomeRecord> outcomes = new CopyOnWriteArrayList<>();
    private final List<MissedDetectionRecord> missed = new CopyOnWriteArrayList<>();

    @Override
    public void record(OutcomeRecord record) {
        outcomes.add(record);
    }

    @Override
    public boolean recordMissed(MissedDetectionRecord record) {
        missed.add(record);
        return true;
    }

    @Override
    public OutcomeStatistics statistics(String situationId, String tenancyId, Instant since) {
        long confirmed = 0, noise = 0, neutral = 0;
        for (var r : outcomes) {
            if (!matches(r.situationId(), situationId) || !matches(r.tenancyId(), tenancyId)) continue;
            if (since != null && r.closedAt() != null && r.closedAt().isBefore(since)) continue;
            switch (r.classification()) {
                case CONFIRMED -> confirmed++;
                case NOISE -> noise++;
                case NEUTRAL -> neutral++;
            }
        }
        long missedCount = missed.stream()
                .filter(m -> matches(m.situationId(), situationId) && matches(m.tenancyId(), tenancyId))
                .filter(m -> since == null || m.recordedAt() == null || !m.recordedAt().isBefore(since))
                .count();
        return new OutcomeStatistics(situationId, tenancyId,
                confirmed + noise + neutral, noise, confirmed, neutral,
                since != null ? since : Instant.EPOCH, missedCount);
    }

    @Override
    public Optional<Instant> lastNoiseDismissalTime(String situationId, String tenancyId, String correlationKey) {
        return Optional.empty();
    }

    @Override
    public Map<String, Long> countByLabel(String situationId, String tenancyId, Instant since) {
        Map<String, Long> counts = new HashMap<>();
        for (var r : outcomes) {
            if (!matches(r.situationId(), situationId) || !matches(r.tenancyId(), tenancyId)) continue;
            if (since != null && r.closedAt() != null && r.closedAt().isBefore(since)) continue;
            counts.merge(r.outcomeLabel(), 1L, Long::sum);
        }
        return counts;
    }

    @Override
    public Map<String, GanglionOutcomeStatistics> ganglionStatistics(String situationId, String tenancyId, Instant since) {
        return Map.of();
    }

    @Override
    public Set<String> distinctTenancies(String situationId) {
        Set<String> tenancies = new HashSet<>();
        outcomes.stream()
                .filter(r -> matches(r.situationId(), situationId))
                .forEach(r -> tenancies.add(r.tenancyId()));
        return tenancies;
    }

    @Override
    public int removeRecordsBefore(String situationId, Instant before) {
        return 0;
    }

    private static boolean matches(String value, String filter) {
        return filter == null || filter.equals(value);
    }
}
