package io.casehub.fsitrading.app.situation;

import io.casehub.platform.api.expression.LambdaExpression;
import io.casehub.ras.api.*;
import jakarta.enterprise.context.ApplicationScoped;

import java.time.Duration;
import java.util.*;
import java.util.function.Function;

@ApplicationScoped
public class FsiTradingSituationDefinitionProvider implements SituationDefinitionProvider {

    public static final String VOLATILITY_SPIKE = "fsitrading.volatility-spike";
    public static final String MARKET_ANOMALY   = "fsitrading.market-anomaly";
    public static final String ACTIVE_BREACH    = "fsitrading.active-breach";

    public static final String FLASH_CRASH       = "fsitrading.flash-crash";
    public static final String LIQUIDITY_GAP     = "fsitrading.liquidity-gap";
    public static final String SUSTAINED_SELLING = "fsitrading.sustained-selling";
    public static final String CORRELATED_MOVES  = "fsitrading.correlated-moves";
    public static final String OVERNIGHT_GAP     = "fsitrading.overnight-gap";

    public static final String FLASH_CRASH_RISK_ESCALATION = "fsitrading.flash-crash-risk-escalation";
    public static final String LIQUIDITY_CRISIS            = "fsitrading.liquidity-crisis";

    private static final String RAS_SITUATION_TRIGGERED = "ras.situation.triggered";

    @Override
    public List<GanglionDescriptor> ganglionDescriptors() {
        return List.of(
                ganglion("volatile-detected", FsiTradingEventTypes.CONDITION, ctx -> {
                    var d = data(ctx);
                    return d != null && "VOLATILE".equals(d.get("to"));
                }, 0.8),
                ganglion("anomalous-detected", FsiTradingEventTypes.CONDITION, ctx -> {
                    var d = data(ctx);
                    return d != null && "ANOMALOUS".equals(d.get("to"));
                }, 0.95),
                ganglion("stable-detected", FsiTradingEventTypes.CONDITION, ctx -> {
                    var d = data(ctx);
                    return d != null && "STABLE".equals(d.get("to"));
                }, 0.9),
                ganglion("breach-signal", FsiTradingEventTypes.SECURITY, ctx -> {
                    var d = data(ctx);
                    return d != null && "BREACH".equals(d.get("category"));
                }, 0.99),
                situationWatcher("fsi-flash-crash-watcher", FLASH_CRASH),
                situationWatcher("fsi-risk-breach-watcher", ACTIVE_BREACH),
                situationWatcher("fsi-liquidity-gap-watcher", LIQUIDITY_GAP),
                situationWatcher("fsi-large-position-watcher", VOLATILITY_SPIKE));
    }

    @Override
    public List<SituationRegistration> registrations() {
        return List.of(
                new SituationRegistration(
                        new SituationDefinition(
                                VOLATILITY_SPIKE,
                                Set.of(FsiTradingEventTypes.CONDITION),
                                Duration.ofMinutes(30),
                                null,
                                new ChainMode.Count("volatile-detected", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(5))),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                MARKET_ANOMALY,
                                Set.of(FsiTradingEventTypes.CONDITION),
                                Duration.ofMinutes(15),
                                null,
                                new ChainMode.Count("anomalous-detected", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(2))),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                ACTIVE_BREACH,
                                Set.of(FsiTradingEventTypes.SECURITY),
                                Duration.ofHours(2),
                                null,
                                new ChainMode.Count("breach-signal", 1),
                                new TriggerAction.CreateCase(
                                        new CaseTriggerConfig("fsitrading", "overnight-incident",
                                                              "1.0", Map.of())),
                                new TriggerMode.FireOnce()),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                FLASH_CRASH,
                                Set.of(FsiTradingEventTypes.PRICE_TICK),
                                Duration.ofMinutes(10),
                                null,
                                new ChainMode.Count("fsi-flash-crash", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(5))),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                LIQUIDITY_GAP,
                                Set.of(FsiTradingEventTypes.SPREAD),
                                Duration.ofMinutes(5),
                                null,
                                new ChainMode.Count("fsi-liquidity-gap", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(3))),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                SUSTAINED_SELLING,
                                Set.of(FsiTradingEventTypes.VOLUME),
                                Duration.ofMinutes(15),
                                null,
                                new ChainMode.Count("fsi-sustained-selling", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(10))),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                CORRELATED_MOVES,
                                Set.of(FsiTradingEventTypes.PRICE_TICK),
                                Duration.ofMinutes(30),
                                null,
                                new ChainMode.Count("fsi-correlated-moves", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(15))),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                OVERNIGHT_GAP,
                                Set.of(FsiTradingEventTypes.PRICE_TICK),
                                Duration.ofHours(1),
                                null,
                                new ChainMode.Count("fsi-overnight-gap", 1),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.FireOnce()),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                FLASH_CRASH_RISK_ESCALATION,
                                Set.of(RAS_SITUATION_TRIGGERED),
                                Duration.ofMinutes(5),
                                null,
                                new ChainMode.And(Set.of("fsi-flash-crash-watcher", "fsi-risk-breach-watcher")),
                                new TriggerAction.CreateCase(
                                        new CaseTriggerConfig("fsitrading", "overnight-incident",
                                                              "1.0", Map.of("severity", "CRITICAL",
                                                                            "reason", "flash-crash-with-risk-breach"))),
                                new TriggerMode.FireOnce()),
                        null),
                new SituationRegistration(
                        new SituationDefinition(
                                LIQUIDITY_CRISIS,
                                Set.of(RAS_SITUATION_TRIGGERED),
                                Duration.ofMinutes(10),
                                null,
                                new ChainMode.And(Set.of("fsi-liquidity-gap-watcher", "fsi-large-position-watcher")),
                                new TriggerAction.NotifyOnly(),
                                new TriggerMode.Repeating(Duration.ofMinutes(10))),
                        null));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> data(Map ctx) {
        Object d = ctx.get("data");
        return d instanceof Map ? (Map<String, Object>) d : null;
    }

    @SuppressWarnings("unchecked")
    private static GanglionDescriptor ganglion(String id, String eventType,
                                               Function<Map, Boolean> condition,
                                               double confidence) {
        return new GanglionDescriptor.ExpressionRules(
                id,
                Set.of(eventType),
                List.of(new GanglionDescriptor.ExpressionRules.Rule(
                        new LambdaExpression<>(condition),
                        DetectionSignal.DETECTED,
                        confidence,
                        null,
                        Map.of())),
                Map.of());
    }

    @SuppressWarnings("unchecked")
    private static GanglionDescriptor situationWatcher(String id, String watchedSituationId) {
        return new GanglionDescriptor.ExpressionRules(
                id,
                Set.of(RAS_SITUATION_TRIGGERED),
                List.of(new GanglionDescriptor.ExpressionRules.Rule(
                        new LambdaExpression<>((Function<Map, Boolean>) ctx -> {
                            Object ext = ctx.get("extensions");
                            if (ext instanceof Map) {
                                return watchedSituationId.equals(((Map<?, ?>) ext).get("situationid"));
                            }
                            return false;
                        }),
                        DetectionSignal.DETECTED,
                        1.0,
                        null,
                        Map.of())),
                Map.of());
    }
}
