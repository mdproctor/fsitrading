# RAS Situation Detection Maturity — DroolsGanglion CEP for Market Patterns

**Issue:** casehubio/fsitrading#79
**Branch:** issue-79-ras-situation-detection-cep
**Date:** 2026-12-25

---

## Summary

Mature fsitrading's situation detection from simple count-based expression-rules ganglions to temporal pattern detection using Drools CEP. Add 5 DroolsGanglion rules for market patterns, 2 meta-situations using expression-rules ganglions that filter on the `situationid` CloudEvent extension, and wire quality metrics through the updated detection outcome observer. YAML migration is deferred — `YamlSituationDefinitionProvider` lives in `casehub-ras` runtime which the protocol forbids as a dependency.

## Motivation

Current detection uses `ExpressionRules` ganglions that fire on a single event match — no temporal reasoning. Market patterns that matter for overnight risk management are inherently temporal: flash crashes unfold over minutes, liquidity gaps persist across multiple readings, selling pressure accumulates. The platform's `casehub-ras-drools` module provides stream-mode Drools CEP with sliding windows and pseudo clocks — exactly what these patterns need.

## Dependencies

### Add

| Artifact | Scope | Rationale |
|----------|-------|-----------|
| `casehub-ras-drools` | compile | DroolsGanglion, DroolsGanglionConfig, DroolsSessionStore, DroolsObjectExtractor |

### Constraint

Per protocol `ras-runtime-not-dependency`: never depend on `casehub-ras` runtime. `casehub-ras-drools` depends only on `casehub-ras-api` — safe.

### YAML Migration Deferred

`YamlSituationDefinitionProvider` resides in `casehub-ras` runtime jar, which the protocol forbids. The existing Java `FsiTradingSituationDefinitionProvider` stays and is extended to include both the existing expression-rules ganglia and the new Drools-backed situations. File a separate issue for creating a `casehub-ras-yaml` module that extracts the YAML parser without CDI beans.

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

`PriceTick` includes `sector` for correlated cross-instrument detection. `VolumeReading.ratio` is `volume / averageVolume` precomputed by the extractor. `PriceTick.marketPhase` is `"OPEN"`, `"CLOSE"`, or `null` — set by the event publisher.

## New Event Types

New CloudEvent types for market data (added to `FsiTradingEventTypes`):

| Constant | Value | Published by |
|----------|-------|-------------|
| `PRICE_TICK` | `fsitrading.market.price-tick` | Market data feed adapter (new) |
| `SPREAD` | `fsitrading.market.spread` | Market data feed adapter (new) |
| `VOLUME` | `fsitrading.market.volume` | Market data feed adapter (new) |

Existing event types (`CONDITION`, `SECURITY`) remain unchanged — the existing ganglions continue to reference them via `FsiTradingEventTypes` constants.

## DroolsObjectExtractor (app module)

`MarketEventExtractor` implements `DroolsObjectExtractor`. It inspects the CloudEvent type and data payload to produce the appropriate typed facts:

| CloudEvent type | Extracts |
|----------------|----------|
| `FsiTradingEventTypes.PRICE_TICK` | `PriceTick` |
| `FsiTradingEventTypes.SPREAD` | `SpreadSnapshot` |
| `FsiTradingEventTypes.VOLUME` | `VolumeReading` |

Unknown event types return an empty list — the extractor is permissive.

## DroolsGanglion Rules

All 5 use `SessionMode.LONG_LIVED` (accumulate state across events) and `ClockMode.PSEUDO` (advance from event timestamps for testability and replay).

DRL sketches below are illustrative — exact syntax refined during TDD. All rules must include deduplication guards (a `FiredFlag` control fact or similar) to prevent re-firing on every incoming tick after the condition is first met.

### 1. Flash Crash Detection (`flash-crash.drl`)

**Pattern:** Price drops > 5% from window high within 10 minutes AND volume spikes > 3× average in the same window.

Uses `accumulate` with `max()` over a `window:time(10m)` to track the rolling high. Fires when the current tick is > 5% below the window high and volume ratio exceeds 3×. A `FiredFlag("flash-crash", instrument)` fact prevents re-fire until the window expires and the flag is retracted by a cleanup rule.

**Ganglion ID:** `fsi-flash-crash`
**Handled event types:** `fsitrading.market.price-tick`

### 2. Liquidity Gap Detection (`liquidity-gap.drl`)

**Pattern:** Minimum spread across the last N readings within 5 minutes exceeds a configured threshold (2× baseline).

Uses `accumulate` with `min()` over `window:time(5m)` and `count()` to verify at least 3 readings exist. The threshold is a global variable set via `DroolsGanglion`'s working memory. Checks the minimum (not average) to ensure ALL recent readings exceeded the threshold — a sustained widening, not a transient spike.

**Ganglion ID:** `fsi-liquidity-gap`
**Handled event types:** `fsitrading.market.spread`

### 3. Sustained Selling Pressure (`sustained-selling.drl`)

**Pattern:** Volume > 2× average sustained for 15 minutes (rolling window).

Uses `accumulate` over `window:time(15m)` counting `VolumeReading` facts with `ratio > 2.0`. Fires when at least 5 high-volume readings accumulate in the window.

**Ganglion ID:** `fsi-sustained-selling`
**Handled event types:** `fsitrading.market.volume`

### 4. Correlated Cross-Instrument Moves (`correlated-moves.drl`)

**Pattern:** 3+ instruments in the same sector show > 3% price drop within 30 minutes.

Two-rule design:
1. **Subsidiary rule:** When a `PriceTick` shows > 3% drop from the instrument's window high, insert a `PriceDropFlag(instrument, sector, dropPct, timestamp)` fact declared as `@role(event)` with `@expires(30m)`.
2. **Main rule:** Accumulate `PriceDropFlag` facts per sector using `collectSet($inst)` to build a `java.util.Set` of distinct instruments, then check `$set.size() >= 3`.

`PriceDropFlag` is a local fact class defined in the DRL, not in the api module.

**Ganglion ID:** `fsi-correlated-moves`
**Handled event types:** `fsitrading.market.price-tick`

### 5. Overnight Gap Detection (`overnight-gap.drl`)

**Pattern:** First price tick after market open differs from last price before close by > 2%.

Matches a `PriceTick(marketPhase == "CLOSE")` retained in the long-lived session and a subsequent `PriceTick(marketPhase == "OPEN")` for the same instrument using `this after $close`. After the rule fires, a cleanup rule retracts the CLOSE fact. All CLOSE facts use `@expires(36h)` to prevent unbounded retention across weekends or holidays.

**Known limitation:** `InMemoryDroolsSessionStore` loses state on restart. If the application restarts between market close and open, the CLOSE fact is lost and the overnight gap goes undetected. This is an acknowledged constraint — mitigated when a persistent `DroolsSessionStore` (from `casehub-ras/drools-reliability`) is wired in.

**Ganglion ID:** `fsi-overnight-gap`
**Handled event types:** `fsitrading.market.price-tick`

## Java Provider Refactoring (app module)

`FsiTradingSituationDefinitionProvider` is refactored (not deleted) to include both:

1. **Existing expression-rules ganglia** — volatile-detected, anomalous-detected, stable-detected, breach-signal (unchanged, using `FsiTradingEventTypes` constants)
2. **New situation registrations** — 5 Drools-backed situations + 2 meta-situations

The existing ganglion constants (`VOLATILITY_SPIKE`, `MARKET_ANOMALY`, `ACTIVE_BREACH`) remain. New constants are added for the 5 Drools situations and 2 meta-situations.

A separate `FsiDroolsGanglionProducer` CDI bean produces 5 `Ganglion` instances:

```java
@ApplicationScoped
public class FsiDroolsGanglionProducer {

    @Produces @ApplicationScoped
    Ganglion flashCrashGanglion(MarketEventExtractor extractor) {
        return new DroolsGanglion(
            new DroolsGanglionConfig("fsi-flash-crash",
                Set.of(FsiTradingEventTypes.PRICE_TICK),
                SessionMode.LONG_LIVED, ClockMode.PSEUDO,
                List.of("rules/flash-crash.drl"), List.of()),
            new InMemoryDroolsSessionStore(),
            List.of(extractor));
    }
    // ... 4 more
}
```

## Meta-Situations

### Why not SituationWatcherGanglion

`SituationWatcherGanglion` does not filter by `situationId` — it fires DETECTED on any `ras.situation.triggered` event regardless of which situation produced it. Using two identically-configured watchers in a `ChainMode.And` means a single trigger event satisfies both sides.

### Approach: expression-rules ganglions filtering on situationid extension

Instead of `SituationWatcherGanglion`, use `ExpressionRules` ganglions with JQ expressions that filter on the `situationid` CloudEvent extension:

```java
ganglion("fsi-flash-crash-watcher",
    Set.of("ras.situation.triggered"),
    ctx -> {
        var ext = ctx.get("extensions");
        return ext instanceof Map && "fsitrading.flash-crash".equals(((Map) ext).get("situationid"));
    },
    1.0)

ganglion("fsi-risk-breach-watcher",
    Set.of("ras.situation.triggered"),
    ctx -> {
        var ext = ctx.get("extensions");
        return ext instanceof Map && "fsitrading.risk-limit-breach".equals(((Map) ext).get("situationid"));
    },
    1.0)
```

This ensures `fsi-flash-crash-watcher` fires only when the flash-crash situation triggers, and `fsi-risk-breach-watcher` fires only when a risk-limit-breach triggers. The AND chain now genuinely requires both distinct situations.

Similarly for the liquidity crisis meta-situation: `fsi-liquidity-gap-watcher` matches `fsitrading.liquidity-gap` and `fsi-large-position-watcher` matches a future `fsitrading.large-position` situation (or an existing risk-related situation).

### Meta-situation definitions

| Meta-situation | Watches | Chain | Action |
|---------------|---------|-------|--------|
| `fsitrading.flash-crash-risk-escalation` | flash-crash + risk-limit-breach (via filtered watchers) | `and` within 5min window | `create-case` → overnight-incident (severity: CRITICAL) |
| `fsitrading.liquidity-crisis` | liquidity-gap + large-position (via filtered watchers) | `and` within 10min window | `notify-only` → deployment adaptation |

### Deployment Adaptation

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

## FsiTradingDeploymentBootstrap Update

The bootstrap injects `FsiTradingSituationDefinitionProvider` and uses `situationProvider.registrations()` to build `clearanceWindows`. The `clearanceWindows` variable is computed but never passed to `compileGoals()` — this is dead code. The injection remains valid since the provider is refactored, not deleted. The dead code should be cleaned up as part of this work.

## Quality Metrics

`FsiDetectionOutcomeObserver` must be updated:
1. Add the new situation IDs to its `RAS_SITUATIONS` set (flash-crash, liquidity-gap, sustained-selling, correlated-moves, overnight-gap, flash-crash-risk-escalation, liquidity-crisis)
2. Remove the compile-time reference to `FsiTradingSituationDefinitionProvider` constants — use string constants or a shared constants class instead

The 5 new DroolsGanglion instances produce `DetectionResult` via the standard `Ganglion.detect()` interface. Per-ganglion quality metrics flow through the existing `DetectionQualityResource`.

## GraalVM Native Image

Drools CEP uses runtime reflection for rule compilation. During implementation, add `@RegisterForReflection` on the `MarketFact` hierarchy and include a `reflect-config.json` for Drools internal classes. Verify the native build passes after adding the dependency.

## Testing Strategy

| Test | What it verifies |
|------|-----------------|
| `MarketEventExtractorTest` | CloudEvent → typed fact extraction for each event type |
| `FlashCrashDroolsTest` | DRL fires on price drop + volume spike within window; no fire outside; dedup guard works |
| `LiquidityGapDroolsTest` | DRL fires on sustained spread widening; no fire on transient spikes |
| `SustainedSellingDroolsTest` | DRL fires on prolonged high-volume; resets after window expires |
| `CorrelatedMovesDroolsTest` | DRL fires when 3+ instruments in sector drop; no fire for 2 |
| `OvernightGapDroolsTest` | DRL fires on gap between close and open prices; CLOSE fact expires after 36h |
| `FsiSituationProviderTest` | All ganglion IDs and situation definitions registered correctly |
| `MetaSituationFilterTest` | Expression-rules watchers fire only for their target situationId, not for other situations |

All Drools tests use `ClockMode.PSEUDO` with `SessionPseudoClock.advanceTime()` for deterministic temporal assertions.

## Upstream Issues

1. **casehubio/parent:** "Add `type: drools` ganglion support to YamlSituationDefinitionProvider" — allows full YAML declaration of DroolsGanglion instances
2. **casehubio/parent:** "Extract `casehub-ras-yaml` module from runtime" — YAML parser without CDI beans, enabling protocol-compliant YAML migration
3. **casehubio/parent:** "Add `watchedSituationId` filter to SituationWatcherGanglion" — enables meta-situations without expression-rules workaround

## References

- `app/src/main/java/io/casehub/fsitrading/app/situation/FsiTradingSituationDefinitionProvider.java` — Java provider being refactored
- `app/src/main/java/io/casehub/fsitrading/app/situation/FsiTradingEventTypes.java` — event type constants
- `app/src/main/java/io/casehub/fsitrading/app/compliance/FsiDetectionOutcomeObserver.java` — outcome observer to update
- `app/src/main/java/io/casehub/fsitrading/app/situation/FsiTradingDeploymentBootstrap.java` — bootstrap with dead clearanceWindows code
- `ras/ras-drools/src/main/java/io/casehub/ras/drools/DroolsGanglion.java` — platform DroolsGanglion
- `ras/ras-drools/src/main/java/io/casehub/ras/drools/DroolsGanglionConfig.java` — config record
- `ras/runtime/src/main/java/io/casehub/ras/runtime/SituationWatcherGanglion.java` — meta-situation ganglion (not used — see §Why not SituationWatcherGanglion)
- `docs/protocols/application/ras-runtime-not-dependency.md` — dependency constraint
- `app/src/main/resources/casehub-deployment.yaml` — deployment adaptations
- `docs/DOMAIN.md` — domain background, overnight problem, market microstructure
