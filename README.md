# OWL2Gen (supports EL & DL)

A configurable OWL 2 ontology generator for benchmarking Description Logic (DL) reasoners. Users pick OWL2
constructs and how many axioms of each they want; the tool generates a domain-agnostic ontology exercising
exactly that selection, verifies its consistency, and reports structural quality metrics (nesting depth,
hierarchy shape, entity connectivity, inferred-vs-asserted axioms) so generated ontologies can be shown to
have genuine structural complexity rather than being repetitive or arbitrary.

## Contents

- [Screenshots](#screenshots)
- [How it works](#how-it-works)
- [Structure](#structure)
- [Running](#running)
- [Using the API directly](#using-the-api-directly)
- [Configuration](#configuration)
- [Troubleshooting](#troubleshooting)
- [Known limitations](#known-limitations)
- [Deferred / future work](#deferred--future-work)

## Screenshots

**Landing page** — overview of the three-step workflow.

![Landing page](Images/OWL2Gen1.png)

**Step 1 – Entities & Constructs** — set entity counts, choose the target profile (DL or EL) and pick constructs by category with per-construct axiom counts.

![Entities and constructs](Images/OWL2Gen2.png)

**Step 2 – Structure** — class hierarchy depth/branching, axiom nesting, and the topology variant(s) to compare.

![Structure](Images/OWL2Gen3.png)

**Step 3 – Reasoning & Output** — consistency-check timeout, "Guarantee consistency" mode, output format and random seed.

![Reasoning and output](Images/OWL2Gen4.png)

**Results** — consistency badge, structural profile metrics, download in the chosen syntax and an interactive graph of the generated ontology.

![Results](Images/OWL2Gen5.png)

## How it works

1. `GET /api/catalog` serves the full OWL2 construct catalog (64 constructs across 8 categories) from one
   enum (`ConstructId`) — the frontend has no hardcoded construct list; it renders whatever the backend
   advertises.
2. `POST /api/generations` takes entity counts, a construct → count map, structural parameters (hierarchy
   depth/branching, axiom nesting depth/probability), one or more topology variants to compare, and a
   reasoning timeout. It creates a job and returns immediately (`202 Accepted`) — generation runs
   asynchronously per variant. The hierarchy and nesting parameters are **targets, not guarantees**: hierarchy
   depth/branching can only be realized through however many `SUB_CLASS_OF` axioms are actually requested in
   the construct/count map, so a high target paired with a low `SUB_CLASS_OF` count will fall well short of
   it — the results view reports achieved-vs-target for both.
3. For each variant: entity pools are seeded, all 64 construct generators build real OWL API axioms by
   drawing from those pools (which entity gets reused is decided by the variant's **attachment strategy** —
   `UNIFORM_RANDOM`, `PREFERENTIAL`, `CHAIN`, or `BALANCED_TREE` — this is what makes "variants" produce
   genuinely different ontology shapes from the same construct/count selection, not just shuffled axioms), a
   constraint guard blocks a small set of known local logical clashes as axioms are added, the ontology is
   verified for consistency via Openllet under a hard time budget (never blocks indefinitely — reports
   `NOT_VERIFIED_TIMEOUT` rather than hanging), and structural quality metrics are computed.
4. `GET /api/generations/{id}` polls job/variant status; `GET /api/generations/{id}/variants/{variant}/ontology`
   downloads the result in RDF/XML, Turtle, OWL/XML, Manchester, or Functional syntax.

## Structure

```
backend/   Java 17, Spring Boot 3.3, OWL API, Openllet. REST API for generation, reasoning, and metrics.
frontend/  Vite + React + TypeScript, Mantine UI. Construct picker, structural controls, results dashboard.
Images/    Screenshots used in this README.
thesis/    Evaluation scripts, results and reference ontologies.
```

The root-level `pom.xml`, `mvnw`, `src/` and `target/`, and the `.js`/`.jsx` files in `frontend/src`, belong to the
2024 version of OWL2Gen. The steps below do not use them: run everything from `backend/` and `frontend/`.

Backend package map (`backend/src/main/java/com/owl2gendl/`):

| Package | Responsibility |
|---|---|
| `catalog` | The construct catalog (`ConstructId`, `ConstructCategory`) — single source of truth |
| `generator` | One `ConstructGenerator` per construct, registered by `ConstructGeneratorRegistry` (fails startup if any construct is missing a generator) |
| `pool` | Reuse-tracked entity pools (classes, properties, individuals, datatypes) |
| `topology` | Attachment strategies, hierarchy shape, axiom nesting — the structural-parameter layer |
| `constraint` | Construction-time clash avoidance (`ConstraintTracker` + a declarative rule registry) |
| `reasoning` | OWL2 profile checking, timeout-bounded consistency verification |
| `metrics` | Structural/graph/reasoning quality metrics |
| `context` | Per-request generation state (`GenerationContext`) — no shared mutable statics |
| `orchestration` | Ties the above together into one generation run per variant |
| `job` | Async job model, in-memory store with TTL eviction |
| `api` | REST controllers, DTOs, request validation, global error handling |

## Running

The first run has three steps: build the patched Openllet (once per machine), start the backend, start the frontend.

### Requirements

- **Git**
- **JDK 17 or newer**
- **Node 20.19+ or 22.12+**
- **Internet access** on the first run, to download Openllet, Maven and the npm packages

You don't need to install Maven: the wrapper in `backend/` downloads it. The commands below are for macOS, Linux and
Git Bash. In PowerShell, use `.\mvnw.cmd` in place of `./mvnw`.

On Windows, the wrapper can fail to start if your user folder has a space in its name (e.g. `C:\Users\Jane Doe\`).
If that happens, install Maven (e.g. `winget install Apache.Maven`) and use `mvn` instead.

### 1. Build the patched Openllet (once)

```
cd backend
git clone -c core.autocrlf=false --depth 1 --branch 2.6.5 https://github.com/Galigator/openllet.git openllet-build
git -C openllet-build apply ../openllet-patch-joincondition-npe.patch
./mvnw -f openllet-build/pom.xml versions:set "-DnewVersion=2.6.5-owl2gendl-patch2" "-DgenerateBackupPoms=false" "-Denforcer.skip"
./mvnw -f openllet-build/pom.xml install -pl module-owlapi -am "-DskipTests" "-Denforcer.skip"
```

This installs Openllet `2.6.5-owl2gendl-patch2` in your local Maven repository (`~/.m2`), where the backend looks for
it. You can then delete `backend/openllet-build`. `-Denforcer.skip` is needed because Openllet's own build refuses
Java 12 and newer.

**Why a patch is needed.** OWL2Gen uses Openllet to check that generated ontologies are consistent. The released
Openllet 2.6.5 can crash with a `NullPointerException` in its rule engine when it compares a data value that is only
known to exist (for example from `C SubClassOf d some string`) and so has no concrete term. OWL2Gen then can't verify
an ontology that may be perfectly valid. This is
[Openllet issue 39](https://github.com/Galigator/openllet/issues/39). The Openllet developers merged a fix in 2021, but
2.6.5 (2019) is still the latest version on Maven Central. Because our patched build is not published either, each
machine has to build it once.

**Versions of the patch.** Results produced with OWL2Gen before this change used `patch1`.

| Build | Two unknown data values |
|---|---|
| `2.6.5-owl2gendl-patch1` | Always treated as equal, like the 2021 Openllet fix. In rare cases it reports a consistent ontology as `INCONSISTENT`. |
| `2.6.5-owl2gendl-patch2` (current) | Treated as equal only if they are the same value in the reasoner's model. |

### 2. Start the backend

```
cd backend
./mvnw spring-boot:run
```

The API runs on `http://localhost:8080`, with Swagger UI at `/swagger-ui.html` and the OpenAPI description at
`/v3/api-docs`. Run the tests with `./mvnw test`.

### 3. Start the frontend

In a second terminal:

```
cd frontend
npm ci
npm run dev
```

Open `http://localhost:5173`. Requests to `/api` are passed on to the backend. `npm run build` makes a production build
in `frontend/dist`.

## Using the API directly

The frontend is optional. With the backend running, start a job:

```
curl -X POST http://localhost:8080/api/generations \
  -H "Content-Type: application/json" \
  -d '{
    "entityCounts": {"classes": 50, "objectProperties": 15, "dataProperties": 5, "individuals": 10},
    "constructs": {"SUB_CLASS_OF": 30, "OBJECT_SOME_VALUES_FROM": 30, "OBJECT_INTERSECTION_OF": 10},
    "variants": ["UNIFORM_RANDOM"],
    "targetProfile": "EL",
    "seed": 1
  }'
```

The reply contains a `jobId`. Use it to check the status, and to download the ontology once the status is `COMPLETED`:

```
curl http://localhost:8080/api/generations/<jobId>
curl -o ontology.owl "http://localhost:8080/api/generations/<jobId>/variants/UNIFORM_RANDOM/ontology?format=RDFXML"
```

- `constructs`: names are listed by `GET /api/catalog`.
- `variants`: `UNIFORM_RANDOM`, `PREFERENTIAL`, `CHAIN`, `BALANCED_TREE`.
- `targetProfile`: `DL` (default) or `EL`.
- `format`: `RDFXML` (default), `TURTLE`, `OWLXML`, `MANCHESTER`, `FUNCTIONAL`.

Jobs are kept in memory only, so download the ontologies you want to keep.

## Configuration

Deployment-level tuning lives in `backend/src/main/resources/application.yml` under `owl2gendl.generation` —
none of it needs a code change or recompile, just an overridden property (env var, `-D` flag, or an
environment-specific Spring profile):

| Property | Default | Controls |
|---|---|---|
| `max-batch-retry-attempts` | 3 | Guarantee Consistency: retries for a single construct-type batch mid-generation |
| `intermediate-check-timeout-seconds` | 3 | Guarantee Consistency: per-batch reasoner check timeout (fails open on timeout) |
| `default-final-verification-timeout-seconds` | 30 | Final consistency check timeout, when a request doesn't set its own |
| `max-inconsistent-attempts` | 3 | Whole-variant regeneration retries (new seed) if final verification is INCONSISTENT |
| `default-classes` / `default-object-properties` / `default-data-properties` / `default-individuals` | 20 / 6 / 3 / 10 | Entity pool sizes when a request leaves them unset |
| `default-hierarchy-target-depth` / `default-hierarchy-branching-factor` | 4 / 3 | Hierarchy shape (`h`) when a request's `structure` is omitted or partial |
| `default-nesting-max-depth` / `default-nesting-probability` | 2 / 0.3 | Axiom nesting (`x`) when a request's `structure` is omitted or partial |

### Reasoners

Openllet is the default everywhere. HermiT is included, and a request can choose it for the final check with
`"reasoning": {"tier": "HERMIT"}`.

[Konclude](https://github.com/konclude/Konclude) is optional and has to be installed separately. Set its path before
starting the backend:

| Environment variable | Example | Effect |
|---|---|---|
| `OWL2GENDL_REASONING_KONCLUDE_EXECUTABLE` | `/opt/konclude/Binaries/Konclude` | Lets a request use `"tier": "KONCLUDE"` |
| `OWL2GENDL_REASONING_FALLBACK_ORDER` | `KONCLUDE,OPENLLET` | Order of reasoners for the checks made during "Guarantee consistency" |

List `KONCLUDE` in the fallback order only when the path is set.

## Troubleshooting

- **`Could not find artifact ...openllet-owlapi:jar:2.6.5-owl2gendl-patch2`**: the patched Openllet isn't in your local
  Maven repository. Do [step 1](#1-build-the-patched-openllet-once).

- **Frontend can't reach the backend / "Could not load construct catalog"**: confirm the backend is running
  on port 8080 and `frontend/vite.config.ts`'s dev proxy target matches.
- **`NoClassDefFoundError` involving `org.jgrapht`**: if you add a JGraphT dependency back to the backend for
  any reason, know that `openllet-core` transitively needs the old (pre-1.2) `jgrapht-core` package layout for
  its own taxonomy cycle detection, which conflicts with any modern JGraphT version on the same classpath.
  The graph metrics in `metrics/EntityRelationGraphBuilder`/`GraphMetricsCalculator` are deliberately
  hand-rolled with plain Java collections instead, specifically to avoid this.
- **A job stays at `RUNNING` forever**: check the backend log for an `Error` (not just an `Exception`) —
  `GenerationJobRunner` catches `Throwable` at both the per-variant and per-job level specifically because a
  classpath conflict once surfaced as a `NoClassDefFoundError`, which a `catch (Exception e)` does not catch.
- **Generation request rejected with 400**: the response body is `{"message": "...", "details": [...]}` —
  common causes are an unknown construct/variant name, a request whose total requested axioms exceed the
  cap (`RequestValidator.MAX_TOTAL_REQUESTED_AXIOMS`, currently 1,500,000 per request), or a structural parameter
  outside its validated range.

## Known limitations

- **EL output is not always in OWL 2 EL.** Combining property chains with property ranges, or `ObjectHasSelf` with
  transitive properties or chains, can break the profile's global restrictions. Check
  `verification.profileGuaranteeSatisfied` in the result, or the "Requested EL" badge in the results view.
- **EL mode covers only part of EL.** Existential restrictions are generated only on the right-hand side
  (`A ⊑ ∃r.B`), never on the left (`∃r.B ⊑ A`). Nested existentials and single-individual nominals are not generated.
- **Reasoners can disagree on `HasKey`.** HermiT misses key violations that depend on a property chain, so it can report
  an inconsistent ontology as `CONSISTENT`. Openllet can occasionally stop with an internal error on ontologies with
  keys, which is reported as `NOT_VERIFIED_ERROR`. Don't treat either one as a check on the other for these ontologies.
- **Fewer axioms than requested.** When no valid choice is left for a construct, its remaining axioms are skipped
  without a warning. Compare the counts in the downloaded ontology if exact numbers matter.

## Deferred / future work

- **Neuro-symbolic reasoner support**: EL++-restricted construct subset, generation driven by which EL
  completion rule/reasoning pattern should be exercisable, dataset-style output (normalized axioms, train/
  test/valid splits) rather than a single ontology file.
- **Schema-based generation**: seed from a real domain TBox (bucket its axioms by construct, scale via reuse/
  renaming) as a second generation pipeline alongside the current from-scratch one.
- **`ChainAttachment` refinement**: currently always reuses the single most-recently-minted entity across
  every pick, which collapses reuse onto one entity rather than forming genuinely sequential chains (A→B→C→D).
  Works correctly (no crash, produces a valid consistent ontology, and is measurably different from the other
  three variants) but doesn't yet produce the "deep chain" shape its name implies.
- A faster reasoning tier for EL. ELK was evaluated and dropped because its OWL API wrapper is incompatible with the
  OWL API version used here (see the comment in `backend/pom.xml`).
