---
id: PP-20261225-33cc01
title: "API modules must have Jandex indexing when used by platform annotation processors"
type: rule
scope: platform
applies_to: "Any api module whose SPI interfaces carry platform annotations scanned at compile time (@RequiresConfirmation, @SimulationEligible)"
severity: critical
refs:
  - api/pom.xml
  - app/pom.xml
violation_hint: "Annotation processor logs 'loaded N Jandex indexes' but generates nothing — the api jar's index is missing from the processor's classloader"
created: 2026-12-25
---

Platform annotation processors (e.g. `ConfirmationDecoratorProcessor`) load Jandex indexes via their own classloader (`getClass().getClassLoader().getResources("META-INF/jandex.idx")`), not the project's compile classpath. Two things are required: (1) add `jandex-maven-plugin` to the api module so its jar contains `META-INF/jandex.idx`, and (2) list the api module as a `<path>` entry in the app module's `annotationProcessorPaths` so the processor's classloader can see it.
