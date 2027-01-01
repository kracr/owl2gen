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
- [Development](#development)
- [Using the API directly](#using-the-api-directly)
- [Configuration](#configuration)
- [Troubleshooting](#troubleshooting)
- [Known limitations](#known-limitations)
- [Deferred / future work](#deferred--future-work)
- [Licence](#licence)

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

1. `GET /api/catalog` serves the full OWL2 construct catalog (69 constructs across 8 categories) from one
   enum (`ConstructId`) — the frontend has no hardcoded construct list; it renders whatever the backend
   advertises.
2. `POST /api/generations` takes entity counts, a construct → count map, structural parameters (hierarchy
   depth/branching, axiom nesting depth/probability), one or more topology variants to compare, and a
   reasoning timeout. It creates a job and returns immediately (`202 Accepted`) — generation runs
   asynchronously per variant. The hierarchy and nesting parameters are **targets, not guarantees**: hierarchy
   depth/branching can only be realized through however many `SUB_CLASS_OF` axioms are actually requested in
   the construct/count map, so a high target paired with a low `SUB_CLASS_OF` count will fall well short of
   it — the results view reports achieved-vs-target for both.
3. For each variant: entity pools are seeded, all 69 construct generators build real OWL API axioms by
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
2024 version of OWL2Gen. The steps below do not use them.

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

### Option 1: Download and run (recommended)

You need **Java 17 or newer**. To check, run `java -version`. If you don't have it, install it from
[Adoptium](https://adoptium.net/).

1. Download `owl2gen.jar` from the [latest release](https://github.com/kracr/owl2gen/releases/latest).
2. In the folder you saved it to, run:

   ```
   java -jar owl2gen.jar
   ```
3. Open <http://localhost:8080>.

Press Ctrl+C to stop it. If port 8080 is already in use, pick another one, for example
`java -jar owl2gen.jar --server.port=8081`, and open that port instead.

### Option 2: Docker

If you already use Docker, you don't need Java. In a clone of this repository, run:

```
docker compose up --build
```

Then open <http://localhost:8080>. The first start takes a few minutes.

### Option 3: Build it from source

You need **JDK 17 or newer** and an internet connection. Everything else is downloaded for you, including Maven and
Node.

On macOS, Linux or Git Bash:

```
git clone https://github.com/kracr/owl2gen.git
cd owl2gen/backend
./mvnw package -Papp -DskipTests
java -jar target/owl2gen.jar
```

In PowerShell:

```
git clone https://github.com/kracr/owl2gen.git
cd owl2gen\backend
.\mvnw.cmd package -Papp -DskipTests
java -jar target\owl2gen.jar
```

Then open <http://localhost:8080>.

## Development

To work on the code, run the backend and the frontend separately, so that frontend changes show up straight away. This
also needs **Node 20.19+ or 22.12+**. In PowerShell, use `.\mvnw.cmd` in place of `./mvnw`.

Backend, on `http://localhost:8080`:

```
cd backend
./mvnw spring-boot:run
```

Frontend, in a second terminal, on `http://localhost:5173`:

```
cd frontend
npm ci
npm run dev
```

Run the backend tests with `./mvnw test`. Swagger UI is at `http://localhost:8080/swagger-ui.html`, and the OpenAPI
description is at `/v3/api-docs`.

### The bundled Openllet

OWL2Gen uses Openllet to check that generated ontologies are consistent. The released
Openllet 2.6.5 can crash with a `NullPointerException` in its rule engine when it compares a data value that is only
known to exist (for example from `C SubClassOf d some string`) and so has no concrete term. OWL2Gen then can't verify
an ontology that may be perfectly valid. This is
[Openllet issue 39](https://github.com/Galigator/openllet/issues/39). The Openllet developers merged a fix in 2021, but
2.6.5 (2019) is still the latest version on Maven Central. So OWL2Gen includes its own corrected build, in
[`backend/openllet`](backend/openllet/README.md).

**Versions of the patch.** Results produced with OWL2Gen before January 2027 used `patch1`.

| Build | Two unknown data values |
|---|---|
| `2.6.5-owl2gendl-patch1` | Always treated as equal, like the 2021 Openllet fix. In rare cases it reports a consistent ontology as `INCONSISTENT`. |
| `2.6.5-owl2gendl-patch2` (current) | Treated as equal only if they are the same value in the reasoner's model. |

## Using the API directly

You can also use OWL2Gen without the web interface. While it is running, start a job:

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

- **`UnsupportedClassVersionError` when starting the jar**: your Java is older than 17. Check with `java -version`.
- **The page at `http://localhost:8080` shows an error, but the API works**: the jar was built without the web interface.
  Build it with `-Papp`, as in [option 3](#option-3-build-it-from-source).
- **`Port 8080 was already in use`**: another program uses the port. See
  [option 1](#option-1-download-and-run-recommended) for how to change it.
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

- **Selecting every construct often gives an inconsistent ontology**, in EL mode too, because reflexive properties,
  domains, ranges and disjointness axioms interact. Select fewer constructs, or set `strictConsistency`.
- **DL output can still fall outside OWL 2 DL** in rare cases that combine property chains with inverse properties.
  Check `verification.profileGuaranteeSatisfied`, or the "Requested DL" badge in the results view.
- **Reasoners can disagree on `HasKey`.** HermiT misses key violations that depend on a property chain, so it can report
  an inconsistent ontology as `CONSISTENT`. Openllet can occasionally stop with an internal error on ontologies with
  keys, which is reported as `NOT_VERIFIED_ERROR`. Don't treat either one as a check on the other for these ontologies.
- **Fewer axioms than requested.** When no valid, distinct choice is left for a construct, its remaining axioms are
  skipped. The results view and the `shortfalls` field of each variant list what is missing. It mostly happens when
  there are few properties for many property axioms: 20 object properties for 10 axioms of each kind is usually enough.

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

## Licence

OWL2Gen's own source code is under the [Apache License 2.0](LICENSE). The jar and the Docker image also contain
third-party software, including a modified Openllet under the GNU AGPL 3.0. See
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
