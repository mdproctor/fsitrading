# Operational Excellence — Notifications, Playbook UI, Grid Layout, LLM Guardrails

> **Date:** 2026-12-26
> **Issue:** casehubio/fsitrading#80
> **Epic:** 4 (Operational Excellence)
> **Scale:** M | **Complexity:** Med

---

## Overview

Five independent platform adoptions that improve operational reliability and trader experience: guaranteed notification delivery, playbook step visualisation, rearrangeable dashboard grid, LLM input/output guardrails, and MemoryEmitter migration.

---

## 1. Notification Pipeline Adoption

### Current state

`FsiIncidentNotifier` observes 4 CDI events and pushes via `EventBroadcaster.broadcast()` on WebSocket topics. No guaranteed delivery — if WebSocket disconnects during an overnight incident, the alert is lost. `GateOpenedEvent` is logged but never pushed.

### Design

Replace `FsiIncidentNotifier` with the platform notification pipeline.

**New class: `FsiNotificationTopicRegistrar`** — registers trading notification topics on startup with delivery tiers.

| CDI Event | Topic | Tier | Rationale |
|-----------|-------|------|-----------|
| `SlaBreachEvent` | `sla-breach` | GUARANTEED (JPA-backed) | MiFID II RTS 6 regulatory obligation |
| `IncidentCreatedEvent` | `incident-created` | GUARANTEED (JPA-backed) | Needs immediate trader attention |
| `GateOpenedEvent` | `gate-opened` | STANDARD | Informational; promoted from log-only |
| `IncidentResolvedEvent` | `incident-resolved` | DIGEST | Rapid-fire during recovery |
| Market CEP events | `market-event` | DIGEST | Flash crashes generate correlated detections |

**New class: `FsiNotificationObserver`** — replaces `FsiIncidentNotifier`. Same CDI event observers, but fires via the notification pipeline instead of `EventBroadcaster`.

**UI:** Wire `notification-inbox` package into both Trading Desk and Ops Centre pages.

**Delivery tracking:** GUARANTEED-tier notifications expose delivery status (sent, delivered, read) via the platform's tracking API. No new REST endpoints needed.

### What gets removed

`FsiIncidentNotifier` — fully replaced.

---

## 2. Grid Layout for Trading Desk and Ops Centre

### Current state

Both pages use `dockWorkbench()` with static centre content. Trading Desk centre: positions table + heatmap. Ops Centre centre: incident dashboard. Neither supports runtime rearrangement.

### Design

Replace the static centre content with `grid()` layout. Dock tool windows stay as-is — grid owns the content area, dock owns the tool windows.

**Trading Desk default grid:**

| Grid item | Position (x,y,w,h) | Notes |
|-----------|---------------------|-------|
| KPI ticker strip | (0,0,12,1) | `fixedWidth` — not rearrangeable |
| Positions table | (0,1,7,4) | Primary work surface |
| P&L heatmap | (7,1,5,4) | Visual position overview |
| Market pulse chart | (0,5,6,3) | Regime/trend visualisation |
| Strategy performance grid | (6,5,6,3) | Per-strategy P&L summary |

**Ops Centre default grid:**

| Grid item | Position (x,y,w,h) | Notes |
|-----------|---------------------|-------|
| Status bar | (0,0,12,1) | `fixedWidth` — incident + SLA badges |
| Incident dashboard | (0,1,8,4) | Primary work surface |
| Active cases summary | (8,1,4,4) | Case status overview |
| Detection feed | (0,5,12,3) | RAS situation stream |

**Grid builder UI:** Enabled by the platform — drag-and-drop placement, resize handles, compaction. No custom code needed for the builder mechanics.

**Layout persistence:** `createRestLayoutStore("/api/layout")` already in use for dock layout. Extends to grid items — layout persisted per-user via `casehub-pages-layout-sqlite` (already a dependency).

---

## 3. Playbook Step Viewer and Wizard

### Current state

5 YAML playbooks exist (`flash-crash-response`, `strategy-evaluation-cycle`, `market-regime-shift`, `overnight-incident`, `risk-escalation`). No visual progression UI. `pages-step-viewer` and `pages-step-wizard` packages are in `.casehub-packages` but not wired.

### Design

**Step-viewer — right dock panel in Ops Centre:**
- New "Playbook" tool window alongside approvals and work items
- Shows step progression for the selected incident's active playbook
- Connected to playbook execution state via push protocol — real-time updates
- Displays: step name, status (pending/active/completed/failed), deadline countdown, completion percentage
- Context-driven: selecting an incident in the centre grid updates the playbook panel

**Step-wizard — bottom dock panel in Ops Centre:**
- New "Playbook Config" tool window alongside SLA policy and compliance panels
- Allows editing playbook step sequences, deadlines, and escalation rules
- Operates on the 5 existing YAML playbooks

**Data flow:** Playbook YAML defines steps. Platform step execution engine tracks progression. Step-viewer subscribes via push. No new backend code for the viewer — UI wiring only.

---

## 4. LLM Guardrails

### Current state

`FsiTradingBeans` injects `Instance<ChatModel>`. `FsiRegimeSummariser` and `FsiNarrativeSummariser` consume it raw. No input/output validation. No `@ChatTimeout` wrapping (though the platform chain provides this automatically).

### Design

Implement two CDI beans auto-discovered by the platform `RouterBeans.routingChatModel()` chain. No manual chain assembly.

**`FsiInputGuardrail implements InputGuardrail`** (`@ApplicationScoped`):
- Instrument allowlist — reject prompts referencing instruments outside the configured trading universe
- Prompt injection rejection — reject prompts attempting to override risk parameters or position limits
- On rejection: returns `GuardrailResult.fail(reason)`. No LLM call is made.

**`FsiOutputGuardrail implements OutputGuardrail`** (`@ApplicationScoped`):
- Position size threshold — reject LLM-suggested sizes exceeding configured limits
- Price sanity bounds — reject generated price targets outside configured deviation from current market
- On rejection: returns `GuardrailResult.fail(reason)` with safe fallback (no trade parameters).

**Configuration:** `@ConfigProperty` values in `application.properties`:
- `fsi.guardrail.instrument-allowlist` — comma-separated instrument identifiers
- `fsi.guardrail.max-position-size` — maximum position size the LLM may suggest
- `fsi.guardrail.price-deviation-pct` — maximum price deviation percentage from current market

**Cleanup:** Verify `FsiTradingBeans` consumes the platform-produced `ChatModel` chain, not a manually-constructed one. If manual, remove that wiring and let `RouterBeans` provide the chain.

**Upgrade path:** When Epic 5 (Multi-Party Authorization + Risk Policy) lands, guardrail beans can derive rules from the normative risk policy hierarchy instead of static config. The `InputGuardrail`/`OutputGuardrail` SPI interface stays the same.

---

## 5. MemoryEmitter Adoption

### Current state

Three classes use `CaseMemoryStore` directly:
- `FsiGdprErasureService` — erasure (delete path)
- `EvaluationResource` — evaluation queries (read path)
- `FsiComplianceService` — compliance scans (read path)

### Design

**Migrates to MemoryEmitter:** Any CBR observer that calls `CaseMemoryStore.store()` — the write path. `MemoryEmitterCore` is fire-and-forget with error swallowing (logs warnings, doesn't throw), which is correct for observation-triggered memory writes.

**Stays on direct API:** `FsiGdprErasureService` (needs delete), `EvaluationResource` (needs read/query), `FsiComplianceService` (needs read/scan). `MemoryEmitter` is write-only — these read/delete operations require the direct API.

**No protocol impact:** `MemoryEmitterCore` lives in `neocortex/memory-core`, not RAS. The `ras-runtime-not-dependency` protocol is not triggered.

---

## Testing Strategy

| Area | Test approach |
|------|---------------|
| Notifications | Unit test: topic registrar produces correct tiers. Integration test: CDI event → notification pipeline → delivery tracking |
| Grid layout | Unit test: grid config produces correct `at()` coordinates. Manual: drag-and-drop, resize, layout persistence |
| Playbook viewer | Unit test: push protocol subscription. Manual: step progression display |
| Guardrails | Unit test: input guardrail rejects unauthorized instruments. Unit test: output guardrail rejects oversized positions. Integration test: full chain produces GuardrailResult.fail |
| MemoryEmitter | Unit test: CBR observer calls `MemoryEmitter.emit()` instead of `CaseMemoryStore.store()` |

---

## Protocols

| Protocol | Applies? | Detail |
|----------|----------|--------|
| `ras-runtime-not-dependency` | No | MemoryEmitter is in neocortex, not RAS |
| `handwritten-endpoint-annotation` | Only if new REST endpoints added | Notification tracking uses platform API; unlikely to need custom endpoints |
| `jandex-annotation-processor-classpath` | No | No new compile-time annotation processing |

---

## References

- `app/src/main/java/io/casehub/fsitrading/app/incident/FsiIncidentNotifier.java` — current notification implementation
- `app/src/main/webui/src/trading-desk.ts` — Trading Desk page definition
- `app/src/main/webui/src/ops-centre.ts` — Ops Centre page definition
- `app/src/main/java/io/casehub/fsitrading/app/FsiTradingBeans.java` — ChatModel injection
- `platform/agent-router RouterBeans.routingChatModel()` — platform decorator chain assembly
- `casehub-platform-guardrail` InputGuardrail/OutputGuardrail SPIs
- `neocortex/memory-core MemoryEmitterCore` — fire-and-forget memory write wrapper
- `.casehub-packages/packages/` — notification-inbox, pages-step-viewer, pages-step-wizard
- `pages-ui/src/dsl/builders.ts` — grid()/at() DSL
- `docs/plans/2026-12-25-platform-adoption-roadmap.md` — Epic 4 checklist
- Issue #80 — epic checklist and gate criteria
