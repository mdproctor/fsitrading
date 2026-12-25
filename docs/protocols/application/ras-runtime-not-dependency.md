---
id: PP-20261225-74bcb6
title: "Do not add casehub-ras runtime as a dependency — provide a @DefaultBean OutcomeLedger locally"
type: rule
scope: application
applies_to: "Application-tier repos (fsitrading, aml, clinical, etc.) that need OutcomeLedger"
severity: important
refs:
  - app/src/main/java/io/casehub/fsitrading/app/compliance/FsiInMemoryOutcomeLedger.java
  - app/src/main/java/io/casehub/fsitrading/app/FsiTradingBeans.java
violation_hint: "CDI deployment error — 'Unsatisfied dependency for type SituationStore' or 'Ambiguous dependencies for type OutcomeLedger'"
created: 2026-12-25
---

The `casehub-ras` runtime jar contains CDI beans (`InMemoryOutcomeLedger`, `MissedDetectionRecorder`, etc.) that transitively require `SituationStore` and other RAS infrastructure. Adding it as a dependency causes unsatisfied dependency errors. Instead, depend only on `casehub-ras-api` and provide a local `@DefaultBean` `OutcomeLedger` implementation (e.g. `FsiInMemoryOutcomeLedger`). This will be displaced when a persistent implementation is available.
