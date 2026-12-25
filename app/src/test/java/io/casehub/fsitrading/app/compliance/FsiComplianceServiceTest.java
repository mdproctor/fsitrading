package io.casehub.fsitrading.app.compliance;

import io.casehub.api.spi.routing.RequirementStatus;
import io.casehub.api.spi.routing.TrustRoutingRequirement;
import io.casehub.platform.api.confirmation.OperationConfirmationProvider;
import io.casehub.ras.api.OutcomeLedger;
import io.casehub.neocortex.memory.cbr.CbrRecordStore;
import io.casehub.neocortex.memory.cbr.CbrScanRequest;
import io.casehub.neocortex.memory.cbr.CbrScanResult;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.enterprise.inject.Instance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class FsiComplianceServiceTest {

    private CbrRecordStore cbrCaseMemoryStore;
    private FsiComplianceService service;

    @SuppressWarnings("unchecked")
    @BeforeEach
    void setUp() {
        cbrCaseMemoryStore = mock(CbrRecordStore.class);
        service = new FsiComplianceService();
        service.meterRegistry = new SimpleMeterRegistry();
        service.cbrCaseMemoryStore = cbrCaseMemoryStore;

        Instance<OperationConfirmationProvider> confirmInstance = mock(Instance.class);
        when(confirmInstance.isResolvable()).thenReturn(true);
        when(confirmInstance.get()).thenReturn(mock(FsiOperationConfirmationProvider.class));
        service.confirmationProvider = confirmInstance;

        Instance<OutcomeLedger> ledgerInstance = mock(Instance.class);
        when(ledgerInstance.isResolvable()).thenReturn(true);
        service.outcomeLedger = ledgerInstance;
    }

    @Test
    void evaluateAllReturnsSevenRequirements() {
        List<TrustRoutingRequirement> requirements = service.evaluateAll();

        assertThat(requirements).hasSize(7);
        assertThat(requirements).extracting(TrustRoutingRequirement::requirementId)
            .containsExactlyInAnyOrder(
                "MIFID2_ART17", "MIFID2_ART17_CONFIRM", "MIFID2_RTS6_MON",
                "MIFID2_RTS6_KILL", "MIFID2_RTS6_DETECT",
                "DODD_FRANK_AUDIT", "MAR_SURVEILLANCE");
    }

    @Test
    void mifidArt17ClosedWhenLedgerTypesExist() {
        TrustRoutingRequirement mifid = service.evaluateMifidArt17();
        assertThat(mifid.status()).isEqualTo(RequirementStatus.CLOSED);
    }

    @Test
    void rts6MonitoringGapWhenNoMetersRegistered() {
        TrustRoutingRequirement rts6 = service.evaluateRts6Monitoring();
        assertThat(rts6.status()).isEqualTo(RequirementStatus.GAP);
    }

    @Test
    void rts6MonitoringClosedWhenMetersExist() {
        service.meterRegistry.counter("strategy.evaluation.count");
        TrustRoutingRequirement rts6 = service.evaluateRts6Monitoring();
        assertThat(rts6.status()).isEqualTo(RequirementStatus.CLOSED);
    }

    @Test
    void doddFrankClosedWhenLedgerServiceExists() {
        TrustRoutingRequirement doddFrank = service.evaluateDoddFrankAudit();
        assertThat(doddFrank.status()).isEqualTo(RequirementStatus.CLOSED);
    }

    @Test
    void marSurveillancePartialWhenNoCbrCases() {
        when(cbrCaseMemoryStore.scan(any(CbrScanRequest.class)))
            .thenReturn(new CbrScanResult(List.of(), null));
        TrustRoutingRequirement mar = service.evaluateMarSurveillance();
        assertThat(mar.status()).isEqualTo(RequirementStatus.PARTIAL);
    }

    @Test
    void art17ConfirmationClosedWhenProviderActive() {
        TrustRoutingRequirement req = service.evaluateArt17Confirmation();
        assertThat(req.requirementId()).isEqualTo("MIFID2_ART17_CONFIRM");
        assertThat(req.status()).isEqualTo(RequirementStatus.CLOSED);
    }

    @SuppressWarnings("unchecked")
    @Test
    void art17ConfirmationGapWhenNoProvider() {
        Instance<OperationConfirmationProvider> emptyInstance = mock(Instance.class);
        when(emptyInstance.isResolvable()).thenReturn(false);
        service.confirmationProvider = emptyInstance;

        TrustRoutingRequirement req = service.evaluateArt17Confirmation();
        assertThat(req.status()).isEqualTo(RequirementStatus.GAP);
    }

    @Test
    void rts6DetectionClosedWhenLedgerAvailable() {
        TrustRoutingRequirement req = service.evaluateRts6Detection();
        assertThat(req.requirementId()).isEqualTo("MIFID2_RTS6_DETECT");
        assertThat(req.status()).isEqualTo(RequirementStatus.CLOSED);
    }

    @SuppressWarnings("unchecked")
    @Test
    void rts6DetectionGapWhenNoLedger() {
        Instance<OutcomeLedger> emptyInstance = mock(Instance.class);
        when(emptyInstance.isResolvable()).thenReturn(false);
        service.outcomeLedger = emptyInstance;

        TrustRoutingRequirement req = service.evaluateRts6Detection();
        assertThat(req.status()).isEqualTo(RequirementStatus.GAP);
    }

    @Test
    void eachRequirementHasRequiredFields() {
        List<TrustRoutingRequirement> requirements = service.evaluateAll();
        for (TrustRoutingRequirement req : requirements) {
            assertThat(req.requirementId()).isNotBlank();
            assertThat(req.citation()).isNotBlank();
            assertThat(req.mechanism()).isNotBlank();
            assertThat(req.status()).isNotNull();
            assertThat(req.decisions()).isNotNull();
        }
    }
}
