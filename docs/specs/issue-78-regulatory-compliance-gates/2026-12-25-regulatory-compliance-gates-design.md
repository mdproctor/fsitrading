# Regulatory Compliance Gates — MiFID II Confirmation + RAS Detection Quality

**Issue:** casehubio/fsitrading#78
**Branch:** issue-78-regulatory-compliance-gates
**Date:** 2026-12-25

## Summary

Add two regulatory compliance layers to fsitrading:

1. **Confirmation gates** — `@RequiresConfirmation` on trade execution SPI, routed to on-call trader via WorkItem. Implements MiFID II Article 17 human oversight requirement.
2. **RAS detection quality tracking** — Wire case outcomes to `OutcomeLedger`, expose missed detection reporting, and surface per-ganglion precision/recall. Implements MiFID II RTS 6 detection accuracy requirement.

Both streams leverage existing platform infrastructure. No new platform capabilities needed.

## Stream 1: Confirmation Gates (MiFID II Art. 17)

### Dependencies

Add to `app/pom.xml`:

```xml
<dependency>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-platform-confirmation</artifactId>
  <version>${casehub.version}</version>
  <scope>runtime</scope>
</dependency>
<dependency>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-platform-confirmation-core</artifactId>
  <version>${casehub.version}</version>
</dependency>
```

Add to `api/pom.xml` (annotation only):

```xml
<dependency>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-platform-api</artifactId>
  <version>${casehub.version}</version>
  <scope>provided</scope>
</dependency>
```

Add annotation processor to `app/pom.xml` compiler plugin:

```xml
<path>
  <groupId>io.casehub</groupId>
  <artifactId>casehub-platform-confirmation-generator</artifactId>
  <version>${casehub.version}</version>
</path>
```

### Component 1: `@RequiresConfirmation` annotation

Annotate `OrderExecutionService.submit()` in `api/`:

```java
@RequiresConfirmation(summary = "Trade execution: {side} {quantity} {instrument} ({type})")
OrderResult submit(String instrument, TradeSide side, int quantity, OrderType type);
```

The `ConfirmationDecoratorProcessor` annotation processor generates a CDI `@Decorator` class (`ConfirmedOrderExecutionService`) at compile time. The decorator calls `ConfirmationInterceptorCore.requireConfirmation()` before delegating to the real implementation. Summary template parameters are interpolated from method arguments.

**Scope:** Only `submit()` is gated. `cancel()` and `status()` are read/cancel operations that don't require confirmation. All position changes (close, liquidate, hedge) flow through `submit()` as orders, so this single gate covers all trade execution paths.

**Fail-closed behavior:** If no `OperationConfirmationProvider` is available, the platform's `NoOpOperationConfirmationProvider` (`@DefaultBean`) throws `ConfirmationRequiredException(DENIED)`. No trade can execute without an active confirmation provider.

### Component 2: `FsiOperationConfirmationProvider`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/FsiOperationConfirmationProvider.java`

**Implements:** `io.casehub.platform.api.confirmation.OperationConfirmationProvider`

**Behavior:**
1. Receives `confirm(actorId, tenancyId, OperationDescriptor)` call from the generated decorator
2. Creates a WorkItem via `OversightGateService.openGate()` with the operation summary and metadata
3. Routes to `fsi-oncall` strategy (same routing as `FsiActionRiskClassifier`)
4. Blocks on WorkItem resolution (the gate service handles the wait)
5. Maps WorkItem outcome to `ConfirmationResult`:
   - WorkItem approved → `CONFIRMED`
   - WorkItem rejected → `DENIED`
   - WorkItem expired (SLA breach) → `EXPIRED`

**CDI:** `@ApplicationScoped`. Displaces the `@DefaultBean` `NoOpOperationConfirmationProvider` automatically.

**Dependencies:** `OversightGateService` (injected)

### Defense-in-depth summary

| Layer | Mechanism | Scope |
|-------|-----------|-------|
| Case/worker level | `FsiActionRiskClassifier` → WorkItem | High-risk actions (counterparty-close, full-liquidation, large portfolio ratio) |
| SPI boundary | `@RequiresConfirmation` → decorator → WorkItem | All trade executions via `OrderExecutionService.submit()` |

## Stream 2: RAS Detection Quality (MiFID II RTS 6)

### Component 3: `FsiDetectionOutcomeObserver`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/FsiDetectionOutcomeObserver.java`

**Pattern:** CDI observer on case lifecycle events, mirroring `FsiCaseOutcomeObserver` in the CBR layer.

**Behavior:**
1. Observes case closed events from the engine
2. Filters for cases that were opened by a RAS situation detection (checks case metadata for situation correlation)
3. Classifies the outcome per situation type using rule-based logic:

| Situation | CONFIRMED | NOISE | NEUTRAL |
|-----------|-----------|-------|---------|
| `VOLATILITY_SPIKE` | Case resulted in position change, loss mitigation, or strategy adjustment | Case closed with no action taken and no adverse market movement in the detection window | Everything else |
| `MARKET_ANOMALY` | Anomaly validated by trader or automated analysis; corrective action taken | False positive — market data was normal, detection was spurious | Anomaly was real but no action required |
| `ACTIVE_BREACH` | Breach confirmed; remediation steps executed | Alert was false — no actual breach detected on investigation | Investigation inconclusive |

4. Calls `OutcomeLedger.record()` with the classification, situation ID, case ID, and ganglion contributions

**Dependencies:** `OutcomeLedger` (injected — `InMemoryOutcomeLedger` from `casehub-ras` already on classpath)

### Component 4: `MissedDetectionResource`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/MissedDetectionResource.java`

**REST API:**

```
POST /api/compliance/missed-detections
  Body: { "situationId": "...", "eventTime": "...", "description": "...", "ganglionIds": ["..."] }
  → 201 Created

GET /api/compliance/missed-detections
  Query: ?since=ISO-8601&situationId=...
  → List<MissedDetectionRecord>
```

**Behavior:**
- POST creates a `MissedDetectionRecord` and calls `OutcomeLedger.recordMissed()`
- GET retrieves recent missed detections for compliance review
- `reportedBy` populated from `CurrentPrincipal`

### Component 5: `DetectionQualityResource`

**Location:** `app/src/main/java/io/casehub/fsitrading/app/compliance/DetectionQualityResource.java`

**REST API:**

```
GET /api/compliance/detection-quality
  Query: ?since=ISO-8601&situationId=...
  → DetectionQualitySummary
```

**Response shape:**

```json
{
  "situationId": "VOLATILITY_SPIKE",
  "since": "2026-01-01T00:00:00Z",
  "overall": {
    "precision": 0.82,
    "noiseRate": 0.18,
    "totalOutcomes": 47
  },
  "ganglions": {
    "volatile-detected": {
      "precision": 0.85,
      "recall": 0.91,
      "confirmed": 34,
      "noise": 6,
      "missed": 3
    }
  }
}
```

**Behavior:** Wraps `OutcomeLedger.statistics()` and `OutcomeLedger.ganglionStatistics()`. Extends the existing `ComplianceResource` pattern.

### Component 6: `FsiComplianceService` updates

Add two new compliance checks to the existing service:

- `MIFID2_ART17_CONFIRM` — verifies `OperationConfirmationProvider` is not the no-op default (i.e., confirmation gates are active)
- `MIFID2_RTS6_DETECT` — verifies `OutcomeLedger` has recent records (detection quality tracking is active)

## Testing

| Component | Test type | Verifies |
|-----------|-----------|----------|
| `FsiOperationConfirmationProvider` | Unit | WorkItem creation, result mapping (CONFIRMED/DENIED/EXPIRED) |
| `FsiDetectionOutcomeObserver` | Unit | Classification rules per situation type, OutcomeLedger.record() called with correct classification |
| `MissedDetectionResource` | Unit | REST contract, OutcomeLedger.recordMissed() delegation |
| `DetectionQualityResource` | Unit | REST contract, statistics aggregation |
| `FsiComplianceService` | Unit | New compliance checks return correct status |
| Confirmation gate flow | Integration | submit() → decorator → WorkItem → resolve → order proceeds/denied |

## References

- `api/.../spi/OrderExecutionService.java` — SPI to annotate
- `app/.../compliance/FsiComplianceService.java` — existing compliance checks
- `app/.../incident/FsiActionRiskClassifier.java` — existing risk gate pattern
- `app/.../cbr/FsiCaseOutcomeObserver.java` — CDI observer pattern to follow
- `app/.../situation/FsiTradingSituationDefinitionProvider.java` — ganglion/situation definitions
- platform `OperationConfirmationProvider` SPI — confirmation routing contract
- platform `ConfirmationDecoratorProcessor` — annotation processor that generates decorators
- platform `OutcomeLedger` — detection outcome recording and statistics
- platform `MissedDetectionRecord` — missed detection API type
- platform `GanglionOutcomeStatistics.recall()` — per-ganglion recall metric
