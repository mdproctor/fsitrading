package io.casehub.fsitrading.app.compliance;

import io.casehub.ras.api.GanglionOutcomeStatistics;
import io.casehub.ras.api.OutcomeStatistics;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DetectionQualityResourceTest {

    @Test
    void returnsQualitySummary() {
        var ledger = new StubOutcomeLedger();
        var resource = new DetectionQualityResource(ledger);

        var summary = resource.quality("fsitrading.volatility-spike",
                "2026-01-01T00:00:00Z", "tenant-1");

        assertNotNull(summary);
        assertEquals("fsitrading.volatility-spike", summary.situationId());
        assertEquals(10, summary.overall().totalOutcomes());
        assertEquals(1, summary.ganglions().size());
        assertTrue(summary.ganglions().containsKey("volatile-detected"));
        assertEquals(8, summary.ganglions().get("volatile-detected").confirmed());
    }

    @Test
    void handlesNullSinceParam() {
        var ledger = new StubOutcomeLedger();
        var resource = new DetectionQualityResource(ledger);

        var summary = resource.quality("fsitrading.volatility-spike", null, "tenant-1");

        assertNotNull(summary);
        assertEquals(Instant.EPOCH, summary.since());
    }

    static class StubOutcomeLedger extends FsiDetectionOutcomeObserverTest.RecordingOutcomeLedger {
        @Override
        public OutcomeStatistics statistics(String situationId, String tenancyId, Instant since) {
            return new OutcomeStatistics(situationId, tenancyId, 10, 2, 8, 0, since);
        }

        @Override
        public Map<String, GanglionOutcomeStatistics> ganglionStatistics(String situationId,
                                                                          String tenancyId,
                                                                          Instant since) {
            return Map.of("volatile-detected",
                    new GanglionOutcomeStatistics("volatile-detected", 10, 2, 8, 0, 1));
        }
    }
}
