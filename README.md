# health-tracker-rest

[![Build and Deploy](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/main.yml/badge.svg)](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/main.yml)
[![Detekt](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/detekt.yml/badge.svg)](https://github.com/Ciunas-Bennett/health-tracker-rest/actions/workflows/detekt.yml)

Kotlin + Javalin REST API backing the HealthTracker app — a SETU Agile Software Development module project. It persists users and their fitness activities and serves a Vue single-page frontend.

## Tech stack

| Layer         | Choice                                                     |
|---------------|------------------------------------------------------------|
| Language      | Kotlin (JVM)                                               |
| Web framework | Javalin (REST API + JavalinVue frontend)                   |
| Persistence   | Exposed SQL toolkit on H2 (dev/test) and PostgreSQL (prod) |
| JSON          | Jackson (incl. Joda-Time modules)                          |
| API docs      | OpenAPI (annotation-driven) + Swagger UI + ReDoc           |
| Testing       | JUnit 5, MockK, Unirest (API integration), Selenium (E2E)  |
| Quality       | Detekt (static analysis), Dokka (KDoc)                     |
| CI/CD         | GitHub Actions → OpenShift (Source-to-Image)               |

## Prerequisites

- JDK 17+
- Maven 3.8+
- Chrome/Chromium (only needed for the Selenium E2E test)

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

## API documentation

With the service running:

- Swagger UI — <http://localhost:8080/swagger>
- ReDoc — <http://localhost:8080/redoc>
- Raw OpenAPI spec — <http://localhost:8080/openapi>

## Testing

```bash
mvn test
```

| Suite                                     | Style                                                         |
|-------------------------------------------|---------------------------------------------------------------|
| `repository/*DAOTest`                     | DAO tests against in-memory H2                                |
| `controllers/HealthTrackerControllerTest` | integration tests via Unirest against a live Javalin instance |
| `controllers/*MockTest`                   | unit tests with MockK                                         |
| `selenium/AddUserTest`                    | E2E browser test (headless Chrome)                            |

## CI/CD

- **`main.yml`** (push to `main`): build → Dokka docs → tests → deploy to OpenShift via S2I.
- **`detekt.yml`** (PRs and pushes): static analysis gate.
- Pull requests are reviewed by [CodeRabbit](https://coderabbit.ai).

## Deployment

Runs as `health-tracker-rest` in the `agile-26-ciunas-bennett` OpenShift project, built with Source-to-Image from the GitHub Actions build artifact.

## License

See [LICENSE](LICENSE).
