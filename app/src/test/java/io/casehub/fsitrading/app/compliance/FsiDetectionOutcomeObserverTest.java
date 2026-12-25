package io.casehub.fsitrading.app.compliance;

import io.casehub.api.spi.CaseOutcomeEvent;
import io.casehub.fsitrading.app.situation.FsiTradingSituationDefinitionProvider;
import io.casehub.ras.api.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.*;

class FsiDetectionOutcomeObserverTest {

    @Test
    void completedVolatilityCaseWithPositionChangeIsConfirmed() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(
                FsiTradingSituationDefinitionProvider.VOLATILITY_SPIKE,
                "COMPLETED",
                Map.of("positionChanged", true)));

        assertEquals(1, ledger.records.size());
        assertEquals(OutcomeClassification.CONFIRMED, ledger.records.get(0).classification());
    }

    @Test
    void completedVolatilityCaseWithNoActionIsNoise() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(
                FsiTradingSituationDefinitionProvider.VOLATILITY_SPIKE,
                "COMPLETED",
                Map.of("positionChanged", false, "adverseMovement", false)));

        assertEquals(1, ledger.records.size());
        assertEquals(OutcomeClassification.NOISE, ledger.records.get(0).classification());
    }

    @Test
    void cancelledCaseIsNeutral() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(
                FsiTradingSituationDefinitionProvider.MARKET_ANOMALY,
                "CANCELLED",
                Map.of()));

        assertEquals(1, ledger.records.size());
        assertEquals(OutcomeClassification.NEUTRAL, ledger.records.get(0).classification());
    }

    @Test
    void anomalyValidatedIsConfirmed() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(
                FsiTradingSituationDefinitionProvider.MARKET_ANOMALY,
                "COMPLETED",
                Map.of("anomalyValidated", true)));

        assertEquals(1, ledger.records.size());
        assertEquals(OutcomeClassification.CONFIRMED, ledger.records.get(0).classification());
    }

    @Test
    void breachFalseAlarmIsNoise() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(
                FsiTradingSituationDefinitionProvider.ACTIVE_BREACH,
                "COMPLETED",
                Map.of("falseAlarm", true)));

        assertEquals(1, ledger.records.size());
        assertEquals(OutcomeClassification.NOISE, ledger.records.get(0).classification());
    }

    @Test
    void nonRasCaseIsIgnored() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(null, "COMPLETED", Map.of()));

        assertTrue(ledger.records.isEmpty());
    }

    @Test
    void outcomeRecordCarriesSituationIdAndCaseId() {
        var ledger = new RecordingOutcomeLedger();
        var observer = new FsiDetectionOutcomeObserver(ledger);

        observer.onOutcome(caseEvent(
                FsiTradingSituationDefinitionProvider.ACTIVE_BREACH,
                "COMPLETED",
                Map.of("breachConfirmed", true)));

        var record = ledger.records.get(0);
        assertEquals(FsiTradingSituationDefinitionProvider.ACTIVE_BREACH, record.situationId());
        assertNotNull(record.caseId());
        assertEquals("tenant-1", record.tenancyId());
    }

    private CaseOutcomeEvent caseEvent(String situationId, String outcomeLabel,
                                        Map<String, Object> caseFileSnapshot) {
        var metadata = situationId != null
                ? Map.<String, Object>of("situationId", situationId)
                : Map.<String, Object>of();
        return new CaseOutcomeEvent(
                "fsitrading", "tenant-1", UUID.randomUUID(),
                caseFileSnapshot, outcomeLabel, Instant.now(), metadata);
    }

    static class RecordingOutcomeLedger implements OutcomeLedger {
        final List<OutcomeRecord> records = new CopyOnWriteArrayList<>();
        final List<MissedDetectionRecord> missedRecords = new CopyOnWriteArrayList<>();

        @Override public void record(OutcomeRecord record) { records.add(record); }
        @Override public boolean recordMissed(MissedDetectionRecord record) { missedRecords.add(record); return true; }
        @Override public OutcomeStatistics statistics(String s, String t, Instant i) { return null; }
        @Override public Optional<Instant> lastNoiseDismissalTime(String s, String t, String c) { return Optional.empty(); }
        @Override public Map<String, Long> countByLabel(String s, String t, Instant i) { return Map.of(); }
        @Override public Map<String, GanglionOutcomeStatistics> ganglionStatistics(String s, String t, Instant i) { return Map.of(); }
        @Override public Set<String> distinctTenancies(String s) { return Set.of(); }
        @Override public int removeRecordsBefore(String s, Instant i) { return 0; }
    }
}
