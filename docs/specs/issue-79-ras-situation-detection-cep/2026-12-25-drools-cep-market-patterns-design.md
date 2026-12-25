# RAS Situation Detection Maturity — DroolsGanglion CEP for Market Patterns

**Issue:** casehubio/fsitrading#79
**Branch:** issue-79-ras-situation-detection-cep
**Date:** 2026-12-25

---

## Summary

Mature fsitrading's situation detection from simple count-based expression-rules ganglions to temporal pattern detection using Drools CEP. Add 5 DroolsGanglion rules for market patterns, 2 meta-situations via SituationWatcherGanglion, migrate situation definitions to YAML, and wire quality metrics through the existing detection outcome observer.

## Motivation

Current detection uses `ExpressionRules` ganglions that fire on a single event match — no temporal reasoning. Market patterns that matter for overnight risk management are inherently temporal: flash crashes unfold over minutes, liquidity gaps persist across multiple readings, selling pressure accumulates. The platform's `casehub-ras-drools` module provides stream-mode Drools CEP with sliding windows and pseudo clocks — exactly what these patterns need.

## Dependencies

### Add

| Artifact | Scope | Rationale |
|----------|-------|-----------|
| `casehub-ras-drools` | compile | DroolsGanglion, DroolsGanglionConfig, DroolsSessionStore, DroolsObjectExtractor |

### Constraint

Per protocol `ras-runtime-not-dependency`: never depend on `casehub-ras` runtime. `casehub-ras-drools` depends only on `casehub-ras-api` — safe.

## Typed Domain Facts (api module)

Sealed interface hierarchy for market event facts. Each record is declared as `@role(event)` with `@timestamp` in the DRL files so Drools CEP can apply temporal operators.

```java
public sealed interface MarketFact permits PriceTick, SpreadSnapshot, VolumeReading {
    String instrument();
    java.time.Instant timestamp();
}

public record PriceTick(String instrument, String sector, double price, double volume,
                        double averageVolume, String marketPhase,
                        Instant timestamp) implements MarketFact {}

public record SpreadSnapshot(String instrument, double bid, double ask, double spread,
                              Instant timestamp) implements MarketFact {}

public record VolumeReading(String instrument, double volume, double averageVolume,
                             double ratio, Instant timestamp) implements MarketFact {}
```

`PriceTick` includes `sector` for correlated cross-instrument detection. `VolumeReading.ratio` is `volume / averageVolume` precomputed by the extractor.

## DroolsObjectExtractor (app module)

`MarketEventExtractor` implements `DroolsObjectExtractor`. It inspects the CloudEvent type and data payload to produce the appropriate typed facts:

| CloudEvent type | Extracts |
|----------------|----------|
| `fsitrading.market.price-tick` | `PriceTick` |
| `fsitrading.market.spread` | `SpreadSnapshot` |
| `fsitrading.market.volume` | `VolumeReading` |

Unknown event types return an empty list — the extractor is permissive.

## DroolsGanglion Rules

All 5 use `SessionMode.LONG_LIVED` (accumulate state across events) and `ClockMode.PSEUDO` (advance from event timestamps for testability and replay).

### 1. Flash Crash Detection (`flash-crash.drl`)

**Pattern:** Price drops > 5% from window high within 10 minutes AND volume spikes > 3× average in the same window.

```
rule "flash-crash-detected"
when
    $current : PriceTick() from entry-point "DEFAULT"
    accumulate(PriceTick(instrument == $current.instrument, $p : price)
                   over window:time(10m) from entry-point "DEFAULT";
               $high : max($p), $count : count($p);
               $count > 1)
    eval(($high - $current.price()) / $high > 0.05)
    eval($current.volume() / $current.averageVolume() > 3.0)
then
    channels["results"].send(new DetectionResult(..., DETECTED, 0.95, evidence));
end
```

**Ganglion ID:** `fsi-flash-crash`
**Handled event types:** `fsitrading.market.price-tick`

### 2. Liquidity Gap Detection (`liquidity-gap.drl`)

**Pattern:** Spread exceeds 2× normal for 3+ consecutive readings within 5 minutes.

```
rule "liquidity-gap-detected"
when
    accumulate(SpreadSnapshot($s : spread) over window:time(5m) from entry-point "DEFAULT";
               $avg : average($s), $count : count($s);
               $count >= 3 && $avg > threshold)
then
    channels["results"].send(new DetectionResult(..., DETECTED, 0.9, evidence));
end
```

**Ganglion ID:** `fsi-liquidity-gap`
**Handled event types:** `fsitrading.market.spread`

### 3. Sustained Selling Pressure (`sustained-selling.drl`)

**Pattern:** Volume > 2× average sustained for 15 minutes (rolling window).

```
rule "sustained-selling-detected"
when
    accumulate(VolumeReading(ratio > 2.0) over window:time(15m) from entry-point "DEFAULT";
               $count : count(1);
               $count >= 5)
then
    channels["results"].send(new DetectionResult(..., DETECTED, 0.85, evidence));
end
```

**Ganglion ID:** `fsi-sustained-selling`
**Handled event types:** `fsitrading.market.volume`

### 4. Correlated Cross-Instrument Moves (`correlated-moves.drl`)

**Pattern:** 3+ instruments in the same sector show > 3% price drop within 30 minutes.

```
rule "correlated-moves-detected"
when
    $trigger : PriceTick() from entry-point "DEFAULT"
    accumulate(PriceTick(sector == $trigger.sector, $inst : instrument, ...)
                   over window:time(30m) from entry-point "DEFAULT";
               $distinctInstruments : count(distinct $inst);
               $distinctInstruments >= 3)
then
    channels["results"].send(new DetectionResult(..., DETECTED, 0.9, evidence));
end
```

This rule requires the extractor to compute price change percentage and include it as a field, or use a helper fact for the previous close. Design note: the DRL will need a `PriceDropFlag` intermediate fact inserted by a subsidiary rule that computes the drop per instrument, then the main rule accumulates distinct instruments with drops.

**Ganglion ID:** `fsi-correlated-moves`
**Handled event types:** `fsitrading.market.price-tick`

### 5. Overnight Gap Detection (`overnight-gap.drl`)

**Pattern:** First price tick after market open differs from last price before close by > 2%.

This requires two facts: a `PriceTick` marked as the last pre-close reading (retained in the long-lived session) and the first post-open reading. The rule fires on the gap between them.

```
rule "overnight-gap-detected"
when
    $close : PriceTick(marketPhase == "CLOSE") from entry-point "DEFAULT"
    $open : PriceTick(marketPhase == "OPEN", instrument == $close.instrument,
                       this after $close) from entry-point "DEFAULT"
    eval(Math.abs($open.price() - $close.price()) / $close.price() > 0.02)
then
    channels["results"].send(new DetectionResult(..., DETECTED, 0.95, evidence));
end
```

Design note: `PriceTick` needs a `marketPhase` field (or the extractor infers it from timestamp + market calendar). For the initial implementation, the CloudEvent data payload includes a `marketPhase` field set by the event publisher.

**Ganglion ID:** `fsi-overnight-gap`
**Handled event types:** `fsitrading.market.price-tick`

## Java DroolsGanglion Provider (app module)

`FsiDroolsGanglionProvider` implements `SituationDefinitionProvider`:

- `ganglionDescriptors()`: returns empty (Drools ganglions are not GanglionDescriptor-based — they're constructed directly)
- Produces 5 `DroolsGanglion` instances via CDI, each with:
  - `DroolsGanglionConfig` specifying ganglion ID, handled event types, session mode (LONG_LIVED), clock mode (PSEUDO), classpath DRL path
  - `InMemoryDroolsSessionStore` (default; displaced by reliable store when available)
  - `MarketEventExtractor` shared across all ganglions
- Registers them with the `SituationDefinitionRegistry` via a custom `Ganglion` CDI producer (one `@Produces` method per ganglion, or a single producer that returns all 5)

Actually — looking at the `SituationDefinitionRegistry` constructor, it accepts `List<Ganglion>` directly via CDI. So the provider just needs to be a CDI bean that `@Produces` the 5 `Ganglion` instances. No need to go through `SituationDefinitionProvider.ganglionDescriptors()`.

```java
@ApplicationScoped
public class FsiDroolsGanglionProducer {

    @Produces @ApplicationScoped
    Ganglion flashCrashGanglion(MarketEventExtractor extractor) {
        return new DroolsGanglion(
            new DroolsGanglionConfig("fsi-flash-crash",
                Set.of("fsitrading.market.price-tick"),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/flash-crash.drl"), List.of()),
            new InMemoryDroolsSessionStore(),
            List.of(extractor));
    }
    // ... 4 more
}
```

## YAML Situation Definitions

`fsi-situations.yaml` in `src/main/resources/META-INF/` (loaded by `YamlSituationDefinitionProvider` via classpath):

### Migrated expression-rules ganglia

```yaml
ganglia:
  - ganglionId: volatile-detected
    type: expression-rules
    handledEventTypes: [fsitrading.market.condition]
    rules:
      - when:
          expression: ".data.to == \"VOLATILE\""
          language: jq
        signal: DETECTED
        confidence: 0.8

  - ganglionId: anomalous-detected
    type: expression-rules
    handledEventTypes: [fsitrading.market.condition]
    rules:
      - when:
          expression: ".data.to == \"ANOMALOUS\""
          language: jq
        signal: DETECTED
        confidence: 0.95

  - ganglionId: stable-detected
    type: expression-rules
    handledEventTypes: [fsitrading.market.condition]
    rules:
      - when:
          expression: ".data.to == \"STABLE\""
          language: jq
        signal: DETECTED
        confidence: 0.9

  - ganglionId: breach-signal
    type: expression-rules
    handledEventTypes: [fsitrading.security.alert]
    rules:
      - when:
          expression: ".data.category == \"BREACH\""
          language: jq
        signal: DETECTED
        confidence: 0.99
```

### Meta-situation ganglia

```yaml
  - ganglionId: fsi-flash-crash-watcher
    type: situation-watcher
    changeTypeMapping:
      triggered: DETECTED
      resolved: ANTI

  - ganglionId: fsi-risk-breach-watcher
    type: situation-watcher
    changeTypeMapping:
      triggered: DETECTED
      resolved: ANTI

  - ganglionId: fsi-liquidity-gap-watcher
    type: situation-watcher
    changeTypeMapping:
      triggered: DETECTED
      resolved: ANTI

  - ganglionId: fsi-large-position-watcher
    type: situation-watcher
    changeTypeMapping:
      triggered: DETECTED
      resolved: ANTI
```

### Situations (migrated + new)

```yaml
situations:
  # --- Migrated from Java ---
  - situationId: fsitrading.volatility-spike
    eventTypes: [fsitrading.market.condition]
    correlationWindow: PT30M
    chainMode:
      type: count
      ganglionId: volatile-detected
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT5M

  - situationId: fsitrading.market-anomaly
    eventTypes: [fsitrading.market.condition]
    correlationWindow: PT15M
    chainMode:
      type: count
      ganglionId: anomalous-detected
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT2M

  - situationId: fsitrading.active-breach
    eventTypes: [fsitrading.security.alert]
    correlationWindow: PT2H
    chainMode:
      type: count
      ganglionId: breach-signal
      requiredCount: 1
    triggerAction:
      type: create-case
      caseNamespace: fsitrading
      caseName: overnight-incident
      caseVersion: "1.0"
    triggerMode:
      type: fire-once

  # --- New Drools-backed situations ---
  - situationId: fsitrading.flash-crash
    eventTypes: [fsitrading.market.price-tick]
    correlationWindow: PT10M
    chainMode:
      type: count
      ganglionId: fsi-flash-crash
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT5M

  - situationId: fsitrading.liquidity-gap
    eventTypes: [fsitrading.market.spread]
    correlationWindow: PT5M
    chainMode:
      type: count
      ganglionId: fsi-liquidity-gap
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT3M

  - situationId: fsitrading.sustained-selling
    eventTypes: [fsitrading.market.volume]
    correlationWindow: PT15M
    chainMode:
      type: count
      ganglionId: fsi-sustained-selling
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT10M

  - situationId: fsitrading.correlated-moves
    eventTypes: [fsitrading.market.price-tick]
    correlationWindow: PT30M
    chainMode:
      type: count
      ganglionId: fsi-correlated-moves
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT15M

  - situationId: fsitrading.overnight-gap
    eventTypes: [fsitrading.market.price-tick]
    correlationWindow: PT1H
    chainMode:
      type: count
      ganglionId: fsi-overnight-gap
      requiredCount: 1
    triggerAction:
      type: notify-only
    triggerMode:
      type: fire-once

  # --- Meta-situations ---
  - situationId: fsitrading.flash-crash-risk-escalation
    eventTypes: [ras.situation.triggered]
    correlationWindow: PT5M
    chainMode:
      type: and
      ganglia: [fsi-flash-crash-watcher, fsi-risk-breach-watcher]
    triggerAction:
      type: create-case
      caseNamespace: fsitrading
      caseName: overnight-incident
      caseVersion: "1.0"
      baseCaseData:
        severity: CRITICAL
        reason: flash-crash-with-risk-breach
    triggerMode:
      type: fire-once

  - situationId: fsitrading.liquidity-crisis
    eventTypes: [ras.situation.triggered]
    correlationWindow: PT10M
    chainMode:
      type: and
      ganglia: [fsi-liquidity-gap-watcher, fsi-large-position-watcher]
    triggerAction:
      type: notify-only
    triggerMode:
      type: repeating
      cooldown: PT10M
```

## Deployment Adaptation

New entry in `casehub-deployment.yaml`:

```yaml
- name: reduce-position-on-liquidity-crisis
  trigger:
    situation: fsitrading.liquidity-crisis
    minConfidence: 0.8
  actions:
    - type: scale
      target: risk-agent
      min: 2
      max: 5
```

## Java Provider Deletion

`FsiTradingSituationDefinitionProvider.java` and its test are deleted. `FsiTradingDeploymentBootstrap` no longer injects it — it uses the YAML provider instead (auto-discovered via CDI from the classpath YAML file).

## Quality Metrics

No new code. The existing `FsiDetectionOutcomeObserver` from issue #78 tracks `DetectionResult` outcomes by ganglion ID. The 5 new DroolsGanglion instances produce `DetectionResult` via the standard `Ganglion.detect()` interface — they're automatically tracked. The `DetectionQualityResource` exposes per-ganglion precision/recall metrics including the new ganglion IDs.

## Testing Strategy

| Test | What it verifies |
|------|-----------------|
| `MarketEventExtractorTest` | CloudEvent → typed fact extraction for each event type |
| `FlashCrashDroolsTest` | DRL rule fires on price drop + volume spike within window; does not fire outside window |
| `LiquidityGapDroolsTest` | DRL rule fires on sustained spread widening; does not fire on transient spikes |
| `SustainedSellingDroolsTest` | DRL rule fires on prolonged high-volume; resets after window expires |
| `CorrelatedMovesDroolsTest` | DRL rule fires when 3+ instruments in sector drop; does not fire for 2 |
| `OvernightGapDroolsTest` | DRL rule fires on gap between close and open prices |
| `FsiSituationYamlTest` | YAML parses correctly; all ganglion IDs resolve; situation definitions match expected structure |
| `MetaSituationIntegrationTest` | SituationWatcherGanglion fires when both child situations trigger within correlation window |

All Drools tests use `ClockMode.PSEUDO` with `SessionPseudoClock.advanceTime()` for deterministic temporal assertions.

## Upstream Issue

File `casehubio/parent` issue: "Add `type: drools` ganglion support to YamlSituationDefinitionProvider" — allows DRL classpath, session mode, clock mode, and extractor config in YAML, eliminating the need for a Java provider.

## References

- `app/src/main/java/io/casehub/fsitrading/app/situation/FsiTradingSituationDefinitionProvider.java` — current Java provider being replaced
- `ras/ras-drools/src/main/java/io/casehub/ras/drools/DroolsGanglion.java` — platform DroolsGanglion
- `ras/ras-drools/src/main/java/io/casehub/ras/drools/DroolsGanglionConfig.java` — config record
- `ras/runtime/src/main/java/io/casehub/ras/runtime/SituationWatcherGanglion.java` — meta-situation ganglion
- `ras/runtime/src/test/java/io/casehub/ras/runtime/YamlSituationDefinitionProviderTest.java` — YAML format reference
- `docs/protocols/application/ras-runtime-not-dependency.md` — dependency constraint
- `app/src/main/resources/casehub-deployment.yaml` — deployment adaptations
- `docs/DOMAIN.md` — domain background, overnight problem, market microstructure
