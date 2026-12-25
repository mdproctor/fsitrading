package io.casehub.fsitrading.app.compliance;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MissedDetectionResourceTest {

    @Test
    void reportDelegatesToLedger() {
        var ledger = new FsiDetectionOutcomeObserverTest.RecordingOutcomeLedger();
        var resource = new MissedDetectionResource(ledger);

        var request = new MissedDetectionResource.MissedDetectionRequest(
                "fsitrading.volatility-spike",
                Instant.parse("2026-12-25T08:00:00Z"),
                "Missed a flash crash on AAPL",
                List.of("volatile-detected"));

        var response = resource.report(request, "trader-1", "tenant-1");

        assertEquals(201, response.getStatus());
        assertEquals(1, ledger.missedRecords.size());
        assertEquals("fsitrading.volatility-spike", ledger.missedRecords.get(0).situationId());
        assertEquals("trader-1", ledger.missedRecords.get(0).reportedBy());
    }

    @Test
    void reportHandlesNullHeaders() {
        var ledger = new FsiDetectionOutcomeObserverTest.RecordingOutcomeLedger();
        var resource = new MissedDetectionResource(ledger);

        var request = new MissedDetectionResource.MissedDetectionRequest(
                "fsitrading.market-anomaly",
                Instant.now(),
                "Test",
                null);

        var response = resource.report(request, null, null);

        assertEquals(201, response.getStatus());
        assertEquals(1, ledger.missedRecords.size());
        assertEquals("unknown", ledger.missedRecords.get(0).reportedBy());
        assertEquals("default", ledger.missedRecords.get(0).tenancyId());
    }
}
