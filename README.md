# reu-refactoring: semantic-equivalence verifier

Checks whether a refactored Java method behaves like the original. The verifier is **sound**: it
answers `EQUIVALENT` only with a proof, and `INCONCLUSIVE` otherwise. It never claims
non-equivalence; that is the job of differential testing. See
[docs/soundness.md](docs/soundness.md) for the argument behind each stage.

## Interface used by the pipeline

```python
from main import checkEquivalence

result, reason = checkEquivalence(original_file, refactored_file, timeout_seconds)
# result: "EQUIVALENT" or "INCONCLUSIVE"   (no other value is ever returned)
# reason: short explanation, ends with the verifier version and git commit
```

`main.py` is the only Python file and contains no verification logic. It runs the Java verifier
(`target/reu-verifier.jar`) and translates its JSON report. Every failure (no Java, no jar, crash,
timeout, unreadable output) comes back as `("INCONCLUSIVE", reason)`; it never raises.

From the command line, as before:

```bash
python main.py Original.java Refactored.java 60
```

Optional environment variables: `REU_VERIFIER_JAR` (path to the jar), `REU_VERIFIER_JAVA`
(java executable; default `$JAVA_HOME/bin/java`, else `java` on `PATH`).

## Build

Requires JDK 17+ and Python 3. Maven is provided by the wrapper.

```bash
./mvnw -q package -DskipTests      # builds target/reu-verifier.jar
./mvnw verify                      # builds and runs every test, including end-to-end
```

As a submodule of the pipeline, build the jar once inside `modules/verification_module/`.

### Static checks (run by every build)

- **Formatting:** Spotless with google-java-format 1.28.0 (the newest Spotless allows on JDK 17) on `src/main/java` and `src/test/java`.
  `./mvnw compile` fails on a violation without changing files; fix with `./mvnw spotless:apply`.
  Corpus fixtures under `src/test/resources` are never formatted.
- **Checker Framework 4.5.0** on `src/main/java`: Nullness, Index, Resource Leak and Optional
  checkers. Any error fails the build. `.mvn/jvm.config` holds the JDK module exports that the
  Checker Framework and google-java-format need.

## Stages

| Order | Stage | Proves | Needs |
|---|---|---|---|
| 0 | `stage0/exact-text` | Source texts identical (line terminators normalized when no `\u` escape is present) | text only |
| 10 | `stage1/alpha-renaming` | Equal up to formatting, comments, and consistent renaming of parameters and local variables | Spoon, loaded only when the stage runs |
| 15 | `stage1/inline-temp` | Equal after inlining single-use temporaries (any type whose value is stored unchanged: not `float`/`double`, no conversion) in either program (Inline Temp / Extract Variable), under the conditions of the KeY-proved model; see `docs/soundness.md` | Spoon, loaded only when the stage runs |
| 16 | `stage1/slide-statements` | Equal after putting the statements of every block into a canonical order, moving a statement only past statements it is independent of (Slide Statements, in either program); see `docs/soundness.md` | Spoon, loaded only when the stage runs |
| 17 | `stage1/consolidate-conditional` | Equal after merging conditions that guard the same statement: nested `if`s into `&&`, and sequential or else-if guards whose body always returns or throws into `\|\|` (Consolidate Conditional Expression, in either program); see `docs/soundness.md` | Spoon, loaded only when the stage runs |
| 18 | `stage1/consolidate-fragments` | Equal after moving statements that both branches of an `if` end with to after it, or start with to before it when the condition is a pure local expression (Consolidate Duplicate Conditional Fragments, in either program); see `docs/soundness.md` | Spoon, loaded only when the stage runs |
| 19 | `stage1/combined` | Equal (up to alpha-renaming) after any sequence of steps of the Stage 1 rules, applied to either program: normalization, then a bounded best-first search; the proof is a replayed certificate; see `docs/soundness.md` and "Combined stage" below | Spoon, loaded only when the stage runs |

### Combined stage

`stage1/combined` composes the Stage 1 rules (`RewriteRules`). Each rule offers its applicable
steps one at a time (`RewriteRule`); a new transformation is added by implementing that interface
and registering it, with no change to the search. The stage first normalizes both programs, under
a few rule orders, then searches from both the original and the normalized programs for a common
program, and replays the certificate it finds before reporting a proof. Every program reached on
either side, during normalization or the search, is recorded in a table for that side (keyed by
its printed form after alpha-renaming), so the two sides meet as soon as each has reached a common
program, not only when two end results or the two programs of one search state are equal. A
meeting is only a candidate until its certificate replays.

For experiments, the search can be configured with Java system properties (for example in
`JAVA_TOOL_OPTIONS`); every variant uses the same limits unless they are set explicitly:

| Property | Default | Meaning |
|---|---|---|
| `reu.combined.normalize` | `true` | Start from normalized programs as well as the originals |
| `reu.combined.search` | `true` | Search after normalization (`false`: normalization only) |
| `reu.combined.guided` | `true` | Rank states by cost plus the difference between the two programs (`false`: by cost only) |
| `reu.combined.twoSided` | `true` | Rewrite both programs (`false`: only the original) |
| `reu.combined.maxDepth` | `8` | Maximum number of steps on both sides together in one search state |
| `reu.combined.maxStates` | `200` | Maximum number of states expanded |
| `reu.combined.maxNormalizingSteps` | `100` | Maximum number of normalizing steps per program |
| `reu.combined.intermediates` | `true` | Use every program normalization passes, not only the end, as a start and possible meeting point |
| `reu.combined.tables` | `true` | Match programs across different states: a program reached on one side meets the same program reached anywhere on the other (`false`: only within one state) |
| `reu.combined.orders` | `3` | Number of rule orders normalization tries (rotations of the registry order; `1`: registry order only) |

Planned: further stage-1 rules, stage 2 (bounded checking, e.g. JBMC), stage 3 (full verification).

### Architecture

```
main.py ──► java -jar reu-verifier.jar ──► StageRunner ──► Stage 0, Stage 1, ... (ServiceLoader)
            (one JSON line on stdout)       one Deadline,
                                            ordering, fail-closed
```

- `reu.verifier.api`: the plug-in contract shared by all stages: `Stage`, `VerificationRequest`
  (file paths and source text only, no parsed model), `StageResult` (`Proved` or `Inconclusive`
  with a `ReasonCode`), `Deadline`.
- `reu.verifier.runner.StageRunner`: runs stages by `order()` under one deadline, stops at the
  first proof. A stage that throws, returns null or overruns the deadline yields an inconclusive
  attempt. An empty or whitespace-only input is rejected with `INPUT_ERROR` before any stage runs.
- `reu.verifier.cli`: command-line entry point and the JSON report (`schemaVersion` 1).

### Adding a stage

1. Implement `reu.verifier.api.Stage` (public class, no-argument constructor, unique `id()` and
   `order()`).
2. Add its class name to `src/main/resources/META-INF/services/reu.verifier.api.Stage`.
3. Add corpus cases (below) and the stage's soundness argument to `docs/soundness.md`.

The runner, CLI and `main.py` do not change. `PluggableStageTest` and `PluggableStageIT` check this
with a fake stage 2.

## Tests

| Kind | Where | Run by |
|---|---|---|
| Unit tests | `src/test/java/**/*Test.java` | `./mvnw test` |
| Labeled corpus | `src/test/resources/corpus/` via `CorpusTest` | `./mvnw test` |
| Property tests (jqwik) | `MetamorphicPropertiesTest` | `./mvnw test` |
| End-to-end: jar, Python adapter, submodule layout, plug-in | `src/test/java/reu/verifier/e2e/*IT.java` | `./mvnw verify` |

Run only the soundness tests with `./mvnw test -Dgroups=soundness`.

### Corpus

Each case is a directory `src/test/resources/corpus/<label>/<name>/` with `Original.java`,
`Refactored.java` and `expected.properties`. Adding a directory adds a test.

- `equivalent/`: must be proved, by the stage named in `provedBy`.
- `non-equivalent/`: must **never** be proved. Each case has a `Witness.java`
  (`public static Object run()`), which the tests compile and run against both versions to confirm
  the behavior really differs.
- `out-of-scope/`: equivalent, but outside what the stages handle yet; must be inconclusive with
  the expected reason (e.g. `stage1/alpha-renaming=UNSUPPORTED_CONSTRUCT`).
