package io.casehub.fsitrading.app.compliance;

import io.casehub.api.spi.CaseOutcomeEvent;
import io.casehub.api.spi.CaseOutcomeObserver;
import io.casehub.fsitrading.app.situation.FsiTradingSituationDefinitionProvider;
import io.casehub.ras.api.OutcomeClassification;
import io.casehub.ras.api.OutcomeLedger;
import io.casehub.ras.api.OutcomeRecord;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.Map;
import java.util.Set;

@ApplicationScoped
public class FsiDetectionOutcomeObserver implements CaseOutcomeObserver {

    private static final Logger LOG = Logger.getLogger(FsiDetectionOutcomeObserver.class);

    private static final Set<String> RAS_SITUATIONS = Set.of(
            FsiTradingSituationDefinitionProvider.VOLATILITY_SPIKE,
            FsiTradingSituationDefinitionProvider.MARKET_ANOMALY,
            FsiTradingSituationDefinitionProvider.ACTIVE_BREACH,
            FsiTradingSituationDefinitionProvider.FLASH_CRASH,
            FsiTradingSituationDefinitionProvider.LIQUIDITY_GAP,
            FsiTradingSituationDefinitionProvider.SUSTAINED_SELLING,
            FsiTradingSituationDefinitionProvider.CORRELATED_MOVES,
            FsiTradingSituationDefinitionProvider.OVERNIGHT_GAP,
            FsiTradingSituationDefinitionProvider.FLASH_CRASH_RISK_ESCALATION,
            FsiTradingSituationDefinitionProvider.LIQUIDITY_CRISIS);

    private final OutcomeLedger outcomeLedger;

    @Inject
    public FsiDetectionOutcomeObserver(OutcomeLedger outcomeLedger) {
        this.outcomeLedger = outcomeLedger;
    }

    @Override
    public void onOutcome(CaseOutcomeEvent event) {
        var situationId = (String) event.metadata().get("situationId");
        if (situationId == null || !RAS_SITUATIONS.contains(situationId)) {
            return;
        }

        var classification = classify(situationId, event);

        outcomeLedger.record(new OutcomeRecord(
                situationId,
                event.caseId().toString(),
                event.tenancyId(),
                event.outcomeLabel(),
                classification,
                event.closedAt(),
                event.caseId()));

        LOG.infof("Detection outcome recorded: situation=%s, case=%s, classification=%s",
                situationId, event.caseId(), classification);
    }

    OutcomeClassification classify(String situationId, CaseOutcomeEvent event) {
        if ("CANCELLED".equals(event.outcomeLabel())) {
            return OutcomeClassification.NEUTRAL;
        }

        var snapshot = event.caseFileSnapshot();

        return switch (situationId) {
            case FsiTradingSituationDefinitionProvider.VOLATILITY_SPIKE ->
                    classifyVolatility(snapshot);
            case FsiTradingSituationDefinitionProvider.MARKET_ANOMALY ->
                    classifyAnomaly(snapshot);
            case FsiTradingSituationDefinitionProvider.ACTIVE_BREACH ->
                    classifyBreach(snapshot);
            default -> OutcomeClassification.NEUTRAL;
        };
    }

    private OutcomeClassification classifyVolatility(Map<String, Object> snapshot) {
        if (Boolean.TRUE.equals(snapshot.get("positionChanged"))) {
            return OutcomeClassification.CONFIRMED;
        }
        if (Boolean.FALSE.equals(snapshot.get("positionChanged"))
                && Boolean.FALSE.equals(snapshot.get("adverseMovement"))) {
            return OutcomeClassification.NOISE;
        }
        return OutcomeClassification.NEUTRAL;
    }

    private OutcomeClassification classifyAnomaly(Map<String, Object> snapshot) {
        if (Boolean.TRUE.equals(snapshot.get("anomalyValidated"))) {
            return OutcomeClassification.CONFIRMED;
        }
        if (Boolean.TRUE.equals(snapshot.get("falsePositive"))) {
            return OutcomeClassification.NOISE;
        }
        return OutcomeClassification.NEUTRAL;
    }

    private OutcomeClassification classifyBreach(Map<String, Object> snapshot) {
        if (Boolean.TRUE.equals(snapshot.get("breachConfirmed"))) {
            return OutcomeClassification.CONFIRMED;
        }
        if (Boolean.TRUE.equals(snapshot.get("falseAlarm"))) {
            return OutcomeClassification.NOISE;
        }
        return OutcomeClassification.NEUTRAL;
    }
}
