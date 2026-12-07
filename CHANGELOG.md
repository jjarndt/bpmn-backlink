# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- Delegates that inherit `JavaDelegate` or `AbstractJavaDelegate` through the
  project's own base classes or interfaces are detected, across files and across
  Java and Kotlin (`class ReserveStockDelegate : LoggingDelegate()`). Kotlin
  `interface` declarations are now part of the scan.
- README section on Kotlin usage: setup, generated syntax, recognised shapes and
  limits.

### Fixed

- `camunda:class` references to nested classes by binary name
  (`com.example.Holder$InvoiceDelegate`) now resolve to the nested delegate
  instead of matching nothing.

## [0.2.0] - 2026-12-07

### Added

- Gradle plugin `net.jakobarndt.bpmnbacklink` with the tasks `bpmnBacklinkUpdate`
  and `bpmnBacklinkCheck` and a `bpmnBacklink { }` extension mirroring the Maven
  parameters. The update runs before compilation and the check is attached to
  `check` by default (`updateBeforeCompile`, `checkOnCheck`). Supports Gradle 8.0+
  and the configuration cache; published to the Gradle Plugin Portal and Maven
  Central.
- Kotlin delegate sources: `.kt` files are scanned for delegates and receive the
  `@CalledFrom` annotation and import (without semicolon), with existing
  formatting left untouched.
- Multiple source roots are scanned in one run. Maven defaults to the project's
  compile source roots (as they stand in `process-sources`, minus generated roots
  below the build directory) plus `src/main/kotlin` when that directory exists;
  Gradle defaults to `src/main/java` and `src/main/kotlin`. A root that does not
  exist is skipped, duplicates are collapsed, and the delegates are sorted across
  all roots so the result does not depend on the order the roots are listed in.
- New Maven parameter `sourceDirectories` (property
  `bpmnBacklink.sourceDirectories`) and new Gradle property `sourceDirectories`
  to configure the roots explicitly.

### Changed

- **Breaking (API):** `BacklinkConfig.sourceDirectory` is now
  `BacklinkConfig.sourceDirectories` (`List<Path>`). `BacklinkConfig.Builder`
  gained `sourceDirectories(List<Path>)`; `sourceDirectory(Path)` remains as a
  deprecated convenience for the single-root case.

### Deprecated

- Maven parameter `sourceDirectory` and Gradle property `sourceDirectory`. Both
  still work: when set explicitly, the named root is the only one scanned.

### Fixed

- Annotations are addressed by the delegate's type name instead of the first
  top-level type of a file, so files with several top-level types are annotated
  on the right type.
- Gradle: `bpmnBacklinkUpdate` now also runs before `compileKotlin`,
  `kaptGenerateStubsKotlin` and `kspKotlin`. Previously it was wired only before
  `compileJava`, which in Kotlin JVM modules runs after `compileKotlin`, so Kotlin
  delegates could be compiled (or processed by kapt/KSP) from sources without
  their up-to-date `@CalledFrom` annotations, and `./gradlew compileKotlin` skipped
  the update entirely.
- Delegate expressions now resolve explicit bean names declared with
  `@Component("...")`, `@Service("...")` or `@Named("...")` in Java and Kotlin
  sources. Empty or non-literal annotation values continue to use the default
  decapitalized class name.

## [0.1.0] - 2026-06-16

### Added

- Initial release of `bpmn-backlink`, a Maven plugin that links Camunda 7 BPMN
  service tasks (and other delegate-bearing elements) to their Java delegates and
  records the mapping as a `@CalledFrom` annotation in the delegate source files.
- Module `bpmn-backlink-annotation`: the `@CalledFrom` annotation.
- Module `bpmn-backlink-core`: BPMN indexing via the Camunda BPMN Model API,
  source-level delegate scanning and annotation rewriting via JavaParser with
  `LexicalPreservingPrinter`. No Maven dependency.
- Module `bpmn-backlink-maven-plugin`: the `update` goal (bound to `process-sources`)
  and the `check` goal (bound to `verify`, fails the build on drift unless
  `failOnDrift=false`).
- Configurable parameters: `sourceDirectory`, `bpmnDirectory`, `bpmnReferenceRoot`,
  `skip`, and `failOnDrift` (check only).
- Delegate references are detected on any BPMN element carrying `camunda:class` or
  `camunda:delegateExpression` (`${bean}` or `#{bean}`), not just service tasks.
- Idempotent rewriting: a second run produces no diff; unreferenced delegates have
  the annotation removed again.
- 100% line and branch coverage gate (JaCoCo) per module, a maven-invoker
  integration test, and a GitHub Actions CI workflow running `mvn verify`.

[Unreleased]: https://github.com/jjarndt/bpmn-backlink/compare/v0.2.0...HEAD
[0.2.0]: https://github.com/jjarndt/bpmn-backlink/compare/v0.1.0...v0.2.0
[0.1.0]: https://github.com/jjarndt/bpmn-backlink/releases/tag/v0.1.0
