# health-tracker-rest

[![Build and Deploy](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/main.yml/badge.svg)](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/main.yml)
[![Detekt](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/detekt.yml/badge.svg)](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/detekt.yml)

Kotlin + Javalin REST API backing the HealthTracker app — a SETU Agile Software Development module project. It persists users and their fitness activities. The Vue 3 web frontend lives in the separate [health-tracker-web](https://github.com/Ciunas-Bennett/health-tracker-web) repository and is deployed to GitHub Pages.

## Tech stack

| Layer       | Choice                                        |
|-------------|-----------------------------------------------|
| Language    | Kotlin (JVM)                                  |
| Web framework | Javalin (REST API)                          |
| Persistence | Exposed SQL toolkit on H2 (dev/test) and PostgreSQL (prod) |
| JSON        | Jackson (incl. Joda-Time modules)             |
| API docs    | OpenAPI (annotation-driven) + Swagger UI + ReDoc |
| Testing     | JUnit 5, MockK, Unirest (API integration)     |
| Quality     | Detekt (static analysis), Dokka (KDoc)        |
| CI/CD       | GitHub Actions → OpenShift (Source-to-Image)  |

## Prerequisites

- JDK 17+
- Maven 3.8+

## Build and run

```bash
mvn clean package                        # runs tests, builds the fat jar
java -jar target/health-tracker-rest-1.0.jar
```

The service listens on `PORT` (default **8080**).

### Database

- **Local/dev:** in-memory H2 database — zero setup, empty on each start.
- **Production (OpenShift):** PostgreSQL, selected automatically when `POSTGRESQL_HOST` is set to anything other than `localhost`:

| Variable                  | Example              | Purpose                                |
|---------------------------|----------------------|----------------------------------------|
| `POSTGRESQL_HOST`         | `postgres.my-ns.svc` | non-`localhost` switches to PostgreSQL |
| `POSTGRESQL_SERVICE_PORT` | `5432`               | port                                   |
| `POSTGRESQL_DATABASE`     | `healthtracker`      | database name                          |
| `POSTGRESQL_USER`         | `sa`                 | user                                   |
| `POSTGRESQL_PASSWORD`     | `…`                  | password                               |

### Web frontend / CORS

Cross-origin requests from the web frontend are allowed. `WEB_ORIGIN` holds a
comma-separated list of allowed origins (scheme included) and defaults to the
Vite dev server, `http://localhost:5173`. The deploy pipeline sets it to the
GitHub Pages origin of the web frontend.

### Authentication

The API issues HMAC-SHA256 JWTs (24h expiry) signed with `JWT_SECRET` —
generate one with at least 32 characters, e.g. `openssl rand -base64 48`.
When unset, a random secret is generated per start: fine for local
development, but all tokens are invalidated on restart. The deploy pipeline
stores the secret in an OpenShift Secret referenced by the deployment.

Passwords are stored as BCrypt hashes (8 characters minimum, 72 bytes maximum
— BCrypt's own limit). User data endpoints require a valid
`Authorization: Bearer <token>` header and are owner-scoped. Email addresses
are unique at the database level; constraint conflicts surface as 409
responses on registration and profile updates.

Accounts that predate authentication have no password and cannot log in.
`POST /api/auth/enroll` sets a password for such an account, preserving its
id and activities. It claims the account for whoever first presents its
email — an accepted trade-off for this deployment, since emails were publicly
listed before authentication existed.

**Existing PostgreSQL databases:** the app creates missing tables and columns
on startup (additive only), which requires a role with DDL rights; a failed
migration aborts startup so a broken rollout is caught before traffic routes.
The unique email index is created with the table on fresh databases; for an
existing table, create it once after resolving any duplicates:

```sql
SELECT email, COUNT(*) FROM users GROUP BY email HAVING COUNT(*) > 1;
CREATE UNIQUE INDEX IF NOT EXISTS uq_users_email ON users(email);
```

## API documentation

With the service running:

- Swagger UI — <http://localhost:8080/swagger>
- ReDoc — <http://localhost:8080/redoc>
- Raw OpenAPI spec — <http://localhost:8080/openapi>

The root path (`/`) returns a JSON service-info payload linking to the documentation.

## Badges (the AI feature)

Logging an activity on consecutive days builds a streak, and reaching 3, 5, 7,
10, 14, 21, 30, 50 or 100 days earns a badge. The badge's title, description,
colour and SVG artwork are generated on the spot by a small language model
running in the cluster (Ollama, `qwen2.5:1.5b` on CPU), so the badges are made
rather than hand-drawn.

- `GET /api/users/{user-id}/badges` returns the badges earned, oldest milestone
  first (own badges only).
- The check runs in the background after `POST /api/activities`: generating a
  badge takes the model 10-30 seconds, and logging an activity never waits for
  it, nor fails because of it.
- The badge is stored once generated, so a badge costs one generation and the
  badges page only reads rows.

Configuration:

| Variable | Default | Purpose |
|---|---|---|
| `OLLAMA_URL` | `http://localhost:11434` | the model server; the deployment sets `http://ollama:11434` |
| `OLLAMA_MODEL` | `qwen2.5:1.5b` | the model to generate with |

`k8s/ollama.yaml` holds the model server's PVC, Deployment and Service, with the
image pinned. The deploy pipeline applies it and sets `OLLAMA_URL` on the app.
Pulling the model is a one-off per cluster (the weights live on the PVC):

```bash
oc exec deployment/ollama -- ollama pull qwen2.5:1.5b
```

**Safety.** The artwork is model output, so it is treated as untrusted input:
`SvgSanitiser` keeps only an allow-list of SVG elements and attributes (no
`<script>`, no `on*` handlers, no `<foreignObject>`, doctypes refused before
parsing), and a badge that fails validation - or a model that is down, slow or
answers nonsense - falls back to a built-in template badge. The model server is
only reachable through its in-cluster Service; there is no public Route.

### How a badge is composed

The model draws the centre emblem; the badge around it is composed in code,
because a 1B model cannot be relied on for the parts that have to be right. For
each badge the server derives the following from the user and the milestone:

| Part | What it is | Why it is not left to the model |
|---|---|---|
| Frame family | medallion, hexagon, rosette or shield | guarantees two users never receive the same object |
| Tier metal | bronze (3), silver (5), gold (7), platinum (10), obsidian (14+) | a 30-day badge must not look like a 3-day one |
| Day marks | one mark per streak day, capped at 20 | encodes the streak in the badge itself |
| Name plate | the owner's first name, a serial and the month it was minted | every model tested placed text badly - clipped, overlapping, or outside the frame |
| Palette | one of eight, from the user id and the milestone | the models painted everything gold |

The emblem is generated twice and the richer candidate is kept: output varies
between a recognisable emblem and a blob, and a badge is generated once and
cached, so the second attempt costs nothing at read time. The emblem is placed in
its own clipped viewport, so an oversized shape cannot escape the frame or cover
the name plate.

### Choosing the model

The default was picked from measurements, not vibes. Six models that fit the
pod (≤1.8 GB weights, CPU only) generated badges for the 3-, 7- and 30-day
milestones, and each answer was scored the way the service validates it -
parseable JSON, the four fields, a `#RRGGBB` colour, field lengths, an
allow-listed SVG that actually draws - plus how much of the worked example the
model copied and whether the title named the right milestone.

With the original prompt every model produced usable badges, but four of them
copied the example SVG verbatim and only the two qwen 1.5B models named the
milestone in two of three cases. Adding two prompt rules - the title must name
the streak, the palette must reflect its length - fixed that without losing the
artwork: both qwen models reached 3/3 correct titles. Telling the models to
invent something entirely new was tried and rejected: they then draw a plain
circle or an empty rectangle.

| model | weights | usable | correct title | median | copies example |
|---|---|---|---|---|---|
| **qwen2.5:1.5b** (default) | 986 MB | 3/3 | 3/3 | 5.8 s | 0.85 |
| qwen2.5-coder:1.5b | 986 MB | 3/3 | 3/3 | 6.2 s | 0.93 |
| qwen2.5:0.5b | 397 MB | 3/3 | 2/3 | 4.9 s | 1.00 |
| granite3.1-moe:1b | 1.4 GB | 3/3 | 2/3 | 2.7 s | 0.62 |
| llama3.2:1b | 1.3 GB | 3/3 | 1/3 | 4.0 s | 1.00 |
| smollm2:1.7b | 1.8 GB | 2/3 | 2/3 | 6.1 s | 0.99 |

Latencies are from a 22-core development machine; the pod has two cores, which
is acceptable because a badge is generated once and then cached.

qwen2.5:1.5b stays the default: the same size as the model already proven in
the pod, the best balance of correctness and variety, and nothing new to pull.
The title no longer depends on it either - a title that does not name the
streak and its owner is replaced, so a 3-day badge cannot claim to be a 10-day
one.

A **larger** model was measured too, because "use a bigger model" is the obvious
answer to "the badges are not unique": on the same personalisation prompt,
`qwen2.5:3b` produced valid badges but plainer artwork (3.6 element types against
4.9, and it drew the owner's name in 4 of 9 attempts against 5 of 8), while
`llama3.2:3b` made the most distinct badges and failed to produce parseable SVG
in 4 of 9. Both also need more room than this namespace provides (about 2.5 GB
resident for a 3B, and a volume larger than the 3 Gi claim). **Diffusion image
models** (FLUX, Qwen-Image) were considered and rejected outright: they need a
GPU, this cluster has none, they emit raster images rather than the SVG this
feature renders and sanitises, and one 512x512 image on two CPU cores would take
minutes and more memory than the pod has.

## Testing

```bash
mvn verify     # the suite, the JaCoCo coverage gate and detekt
```

| Suite | Style |
|---|---|
| `repository/*DAOTest` | DAO tests against in-memory H2 |
| `controllers/HealthTrackerControllerTest` | integration tests via Unirest against a live Javalin instance |
| `controllers/*MockTest` | unit tests with MockK |
| `domain/*PropertyTest` | property-based tests with Kotest |

### Browser end-to-end tests

The Selenium suite drives the deployed web client through the whole journey —
register, log back in, create a goal, log an activity and watch the progress
panel account for it:

```bash
mvn -Pe2e test-compile failsafe:integration-test failsafe:verify
```

The UI lives in the [health-tracker-web](https://github.com/Ciunas-Bennett/health-tracker-web)
repository, so the suite runs against the deployment rather than a locally
started page: `E2E_WEB_URL` retargets it (a local `npm run preview`, for
instance) and `E2E_CHROME_BINARY` points it at a specific browser — Fedora
installs Chromium, CI images ship Chrome. Every run registers a throwaway
user, so repeated runs do not collide. A failed run writes the page it was
looking at to `target/e2e-failure.txt`.

### Postman collection

`postman/` holds a collection and environment that walk the API in the order a
client uses it — register, log in, create a goal, log an activity, read the
progress and both timelines, then clean up:

```bash
newman run postman/HealthTracker.postman_collection.json \
  -e postman/HealthTracker.postman_environment.json
```

Each run registers its own throwaway user and asserts as it goes (21 requests,
35 assertions), so it is safe to repeat. The environment targets a server on
`http://localhost:8080`; to run it against the deployment, set `baseUrl` to
`https://health-tracker-rest-agile-26-ciunas-bennett.apps.ocp-rh-ai.waltoninstitute.ie`
and allow that host's self-signed certificate in Postman. The collection also
imports into Postman itself.

Coverage is measured on every build. The report is written to
`target/site/jacoco`, and `mvn verify` fails below **95% line / 85% branch**
overall and **80% line per package** (the bootstrap classes — `App.kt` and the
`config` package — are excluded; they can only be exercised by starting the
service). The report for `main` is published at
<https://ciunas-bennett.github.io/health-tracker-rest/>.

## Architecture

Two repositories, two deployments, one product:

```
  browser
     |
     |  Vue 3 SPA (GitHub Pages)          -- static build, VITE_API_URL baked in at build time
     v
  Javalin API (OpenShift, S2I)            -- JSON + Bearer JWT, owner-scoped
     |                    \
     |                     `-- Ollama Service (in-cluster, CPU)      -- badge artwork on demand
     v
  PostgreSQL (OpenShift)                  -- users, activities, goals, badges
```

| Part | Repository | Deployed to | Notes |
|---|---|---|---|
| REST API | [health-tracker-rest](https://github.com/Ciunas-Bennett/health-tracker-rest) | OpenShift (`health-tracker-rest` in `agile-26-ciunas-bennett`) | S2I from the CI build artifact; Recreate strategy |
| Web client | [health-tracker-web](https://github.com/Ciunas-Bennett/health-tracker-web) | GitHub Pages | https://ciunas-bennett.github.io/health-tracker-web/ |
| Model server | this repo (`k8s/ollama.yaml`) | OpenShift | `qwen2.5:1.5b` on CPU, models on a PVC, no public Route |

The two halves are wired by configuration rather than by code: the SPA is built
with `VITE_API_URL` pointing at the API's route, and the API allows that origin
through `WEB_ORIGIN`. Neither repository can break the other's build.

## Configuration

Everything the service reads from its environment, with the values the
deployment uses:

| Variable | Default | Purpose |
|---|---|---|
| `PORT` | `8080` | listen port (the platform assigns it in a container) |
| `POSTGRESQL_HOST` | `localhost` | `localhost` selects the in-memory H2 database for development; anything else is PostgreSQL |
| `POSTGRESQL_SERVICE_PORT` | `5432` | database port |
| `POSTGRESQL_DATABASE` | `""` | database name |
| `POSTGRESQL_USER` / `POSTGRESQL_PASSWORD` | `sa` / `""` | database credentials |
| `WEB_ORIGIN` | `http://localhost:5173` | comma-separated CORS origins; the deployment passes the Pages origin plus the Vite dev server |
| `JWT_SECRET` | random per start | token-signing key (>=32 chars in production); the deploy job stores it in the OpenShift Secret `health-tracker-jwt` |
| `OLLAMA_URL` | `http://localhost:11434` | model server; the deployment sets `http://ollama:11434` |
| `OLLAMA_MODEL` | `qwen2.5:1.5b` | model used for badge artwork (see "Choosing the model") |

Test-only variables: `E2E_WEB_URL` and `E2E_CHROME_BINARY` retarget the browser
suite, `TEST_JWT_SECRET` is pinned by the test server.

## CI/CD

- **`main.yml`** (push to `main`): build -> Dokka docs -> tests + coverage gate -> deploy to OpenShift via S2I (also sets `WEB_ORIGIN` on the deployment) -> publish the coverage report to GitHub Pages -> run the browser suite against the fresh deployment.
- **`detekt.yml`** (PRs): static analysis gate.
- AI code review: the CodeRabbit GitHub App reviewed pull requests during
  Phases 0–5; its free plan now requires a repository with 10+ stars, so the
  same reviewer runs locally before each push
  (`coderabbit review --committed --base main --gate major`). The findings and
  the responses are recorded in [`docs/AI_REVIEW_LOG.md`](docs/AI_REVIEW_LOG.md).

The coverage site uses GitHub Pages with the *GitHub Actions* source, so the
repository needs Settings → Pages → Source = "GitHub Actions" enabled once.

## Deployment

Runs as `health-tracker-rest` in the `agile-26-ciunas-bennett` OpenShift project, built with Source-to-Image from the GitHub Actions build artifact. The web frontend deploys separately — see the [health-tracker-web](https://github.com/Ciunas-Bennett/health-tracker-web) repository.

The deployment uses the **Recreate** strategy: previous pods terminate before the new
revision serves traffic, so an authenticated revision and an unauthenticated one are
never simultaneously reachable on the public route. Consequently, a rollback to a
pre-authentication revision must not serve traffic against the production database —
treat such exposure as a data incident.

### What the pipeline does to the cluster

1. Applies `k8s/ollama.yaml`, so the model server's version is the committed,
   pinned one rather than whatever was applied by hand.
2. Sets `OLLAMA_URL`, `WEB_ORIGIN`, and the JWT key (from an OpenShift Secret,
   so the key is never a literal Deployment value).
3. Patches the strategy to Recreate and starts the S2I build from `target/`.
4. Waits for the rollout, then runs the browser suite against it.

### Deploy identity

CI does not use a personal login token. It authenticates as the service account
`github-deploy`, which holds `admin` in this project only, with a one-year bound
token stored as the `OPENSHIFT_TOKEN` secret; the API server's certificate is
verified against `OPENSHIFT_CA_CERT` rather than skipped. Rotating the token is
one command:

```bash
oc create token github-deploy -n agile-26-ciunas-bennett --duration=8760h \
  | gh secret set OPENSHIFT_TOKEN -R Ciunas-Bennett/health-tracker-rest
```

Freeing it entirely: `oc delete sa github-deploy` invalidates every token issued
to it (recreate the account, role binding and secret afterwards).

## License

See [LICENSE](LICENSE).
