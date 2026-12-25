# FSI Trading — Platform Adoption Roadmap

> **Date:** 2026-12-25
> **Source:** Platform adoption audit (`parent/docs/audit/2026-12-25-fsitrading-audit.md`)
> **Scope:** Concrete epics for adopting platform capabilities through the trading/regulatory domain.

---

## Overview

Six sequenced epics, each with clear gates. Epics 1-2 are prerequisites — the build must pass and compliance gates must exist before any other work proceeds. Epics 3-4 are parallel-safe. Epic 5 depends on epics 2-3. Epic 6 depends on epics 1 and 4.

```
Epic 1 (Build Health)
  └→ Epic 2 (Compliance Gates)
       └→ Epic 5 (Multi-Party Auth)
  └→ Epic 3 (RAS CEP) ─→ Epic 5
  └→ Epic 4 (Ops Excellence)
       └→ Epic 6 (Voice-Activated Trading)
```

---

## Epic 1: Build Health + ChatModel Completion

**Scale:** S | **Complexity:** Low | **Depends on:** nothing | **Blocks:** everything

The build is broken. `DecisionNarrativePipeline` in agency still expects `AgentProvider` but `FsiTradingBeans` passes `ChatModel`. Nothing else can proceed until this is fixed.

### Checklist

- [ ] Fix `DecisionNarrativePipeline` constructor — refresh agency SNAPSHOT or verify jar alignment
- [ ] Replace `DefaultLlmProviderProducer` (`Function<String, CompletionStage<String>>`) with direct `ChatModel` injection in pipeline classes (`FsiRegimeSummariser`, `FsiNarrativeSummariser`, etc.)
- [ ] Apply `@ChatTimeout` annotation to all `ChatModel` injection points
- [ ] Verify `TimeoutChatModel` wrapping is active in the decorator chain
- [ ] Verify no remaining dead `AgentProvider` references (grep shows clean, but verify post-build)
- [ ] Fix #76 / #73: `ledger_subject_sequence` missing in reactor — Flyway migration ordering
- [ ] `mvn install` passes with all unit tests green

### Gate

Build passes. All unit tests green. No stale API references.

---

## Epic 2: Regulatory Compliance Gates (MiFID II)

**Scale:** M | **Complexity:** Med | **Depends on:** Epic 1 | **Blocks:** Epic 5

MiFID II Article 17 requires human oversight for algorithmic trading decisions. The existing `ActionRiskClassifier` gates at the case/worker level, but `@RequiresConfirmation` adds fail-closed gates at the SPI boundary — defense in depth.

### Checklist

- [ ] Add `@RequiresConfirmation` to `OrderExecutionService.execute()`
- [ ] Add `@RequiresConfirmation` to position change operations (close, liquidate, hedge)
- [ ] Implement `ConfirmationProvider` SPI that routes to on-call trader via WorkItem
- [ ] Wire confirmation UI into Ops Centre approval gate panel
- [ ] Implement RAS missed detection tracking — `MissedDetectionRecord` JPA entity + REST endpoint
- [ ] Implement RAS feedback loop — case outcomes feed `OutcomeLedger`, tune ganglion thresholds
- [ ] Implement `GanglionOutcomeStatistics.recall()` — per-ganglion precision/recall metrics
- [ ] Add compliance reporting endpoint: detection accuracy summary for regulatory evidence

### Gate

Every trade execution path has a confirmation gate. `ConfirmationRequiredException` thrown when no provider available (fail-closed). Detection quality tracked and reportable.

---

## Epic 3: Situation Detection Maturity (RAS CEP)

**Scale:** L | **Complexity:** Med | **Depends on:** Epic 1 | **Blocks:** Epic 5 (partially)

The current situation detection uses simple count-based ganglion descriptors. Market pattern detection needs temporal reasoning — Drools CEP with stream-mode sessions and temporal windows.

### Checklist

- [ ] Add `ras-drools` dependency
- [ ] Implement DroolsGanglion rules:
  - Flash crash detection (rapid price drop + volume spike within temporal window)
  - Liquidity gap detection (sustained spread widening)
  - Sustained selling pressure (volume > 2× average for N minutes)
  - Correlated cross-instrument moves (sector-wide selloff)
  - Overnight gap detection (price discontinuity at market open)
- [ ] Implement meta-situations via `SituationWatcherGanglion`:
  - "Flash crash AND risk limit near breach" → auto-escalate severity
  - "Liquidity gap AND large open position" → trigger position reduction
- [ ] Migrate `FsiTradingSituationDefinitionProvider` to YAML via `SituationYamlRegistrar`
- [ ] Add per-ganglion quality metrics dashboard (precision/recall per detection type)

### Gate

At least 3 DroolsGanglion rules detecting temporal patterns. At least 1 meta-situation. YAML situation definitions replace Java provider.

---

## Epic 4: Operational Excellence (Notifications + UI + Grid Layout)

**Scale:** M | **Complexity:** Med | **Depends on:** Epic 1 | **Blocks:** nothing

Guaranteed notification delivery, playbook visibility, and trader-customisable dashboard layout.

### Checklist

- [ ] Adopt platform notification pipeline — replace `FsiIncidentNotifier`:
  - Configure subscription engine for trading notification topics
  - Implement delivery tracking for SLA breach alerts
  - Add digest batching for rapid-fire market events
  - Add guaranteed delivery for critical alerts (JPA backend)
- [ ] Wire `pages-step-viewer` into Ops Centre incident detail view
  - Connect to playbook execution state via push protocol
  - Show step progression, deadline countdown, completion status
- [ ] Wire `pages-step-wizard` for playbook configuration UI
- [ ] Adopt grid layout for Trading Desk and Ops Centre content panes:
  - Compose with existing `dockWorkbench` — grid owns the content area, dock owns the tool windows
  - Enable the grid builder UI: drag-and-drop placement, resize handles, compaction
  - Use `fixedWidth` for KPI ticker strips and status bars
  - Persist layout per-user via `casehub-pages-layout-sqlite` (already a dependency)
  - Traders rearrange P&L heatmap, market pulse, position table, strategy grid at runtime
- [ ] Add InputGuardrailChatModel for trading LLM safety:
  - Reject prompts referencing unauthorized instruments
  - Validate instrument identifiers in LLM-generated parameters
- [ ] Add OutputGuardrailChatModel for LLM output validation:
  - Validate generated trade parameters are within risk limits
  - Reject LLM outputs that contain position sizes exceeding thresholds
- [ ] Adopt `MemoryEmitter` — replace direct `CaseMemoryStore` API usage in CBR observers

### Gate

SLA breach alerts have guaranteed delivery with delivery tracking. Playbook step progression visible in Ops Centre. LLM guardrails active on trading ChatModel chain. Trading Desk content pane uses grid layout with builder UI — traders can rearrange panels at runtime.

---

## Epic 5: Multi-Party Authorization + Risk Policy

**Scale:** M | **Complexity:** Med | **Depends on:** Epics 2, 3 | **Blocks:** nothing

Multi-reviewer approval for large trades and layered risk policy resolution.

### Checklist

- [ ] Adopt `JudgmentProjection` for multi-reviewer trade approval:
  - Define approval policies: dual approval (risk + portfolio), quorum for large trades
  - Wire into existing oversight gate flow
  - Configure per-trade-size approval requirements
- [ ] Adopt normative conflict resolution for layered risk policies:
  - Model risk hierarchy: global → desk → strategy → instrument
  - Use `MostRestrictive` as default resolution strategy
  - Implement `NormSpecificity` levels for trading policy scopes
- [ ] Adopt trust-weighted CBR retrieval:
  - Configure CBR retrieval decorator to modulate scores by agent trust
  - Verify trust scores integrate correctly with `FsiPlanAdapter`
- [ ] Adopt `CbrPlanEnsembleAnalyzer`:
  - When multiple similar incidents are retrieved, analyze cross-plan structural consensus
  - Surface consensus actions to the trader via the incident detail view

### Gate

Large trades require quorum approval. Risk policies resolve correctly when global, desk, and instrument limits conflict. CBR retrieval quality improves with trust weighting.

---

## Epic 6: Voice-Activated Trading (STT/TTS + Reflex + IntentNormaliser)

**Scale:** L | **Complexity:** Med | **Depends on:** Epics 1, 4 (playbook viewer) | **Blocks:** nothing

Voice-to-orchestration chain for overnight home traders. Reflex actions trigger YAML playbooks via voice or text commands.

### Checklist

- [ ] Adopt avatar speech pipeline for voice I/O:
  - WebSocket STT/TTS integration
  - Endpoint detection for natural conversation
  - Connect to Trading Desk / Ops Centre as voice channel
- [ ] Register trading intents with IntentNormaliser:
  - Playbook trigger intents: "flash crash response", "regime shift", "risk escalation", etc.
  - Routine operation intents: "approve the pending order", "show AAPL positions", "halt trading"
  - Per-trader calibration: learn phrasing patterns per principal
- [ ] Implement `ReflexEvaluator` for trading command dispatch:
  - Playbook triggers: reflex fires the named playbook's YAML step sequence
  - Routine operations: reflex executes directly (approve, query, status)
  - High-risk operations: reflex routes through `@RequiresConfirmation` before execution
- [ ] Wire reflex → playbook chain:
  - Reflex action resolves to `casehub:step-file` dispatch for playbook execution
  - Playbook context populated from voice command parameters + current market state
  - Playbook outcomes fed back to CBR as normal
- [ ] Voice briefing on incident detection:
  - SLA breach alert triggers voice summary: severity, affected instruments, exposed positions, recommended action
  - Trader responds verbally to approve, modify, or escalate

### Gate

Trader can trigger flash-crash-response playbook by voice command. Routine approvals (approve pending order) work via reflex without UI. Voice briefing delivered on incident detection.

---

## Parked Items (Not in Roadmap)

| Item | Unpark Criteria | Why Parked |
|------|-----------------|-----------|
| PatternModel for existing orchestration | New multi-agent coordination pattern needed beyond current deliberation | Working Java orchestration — rewriting for style is churn |
| CBR TimeSeries/DiscreteSequence features | Feature schema design research complete — how to represent OHLCV as TimeSeries fields | Needs research on schema design before implementation |
| MindMap / Knowledge Graph | LLM agents need to reason about instrument relationships | No LLM agent currently queries relationships dynamically |
| ACL for position/strategy permissions | Multi-user trading access with role-based data scoping | Single-user system currently |
| Service Connections for broker APIs | Real broker API integration begins (not synthetic data) | All market data is synthetic |
| Graph editor for case flow visualization | Case flow complexity increases beyond simple state machines | Current playbooks are readable as YAML |
