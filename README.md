# Fitness Platform — Spring Boot Microservices with RAG Coaching

[![Java 21](https://img.shields.io/badge/Java-21-007396?style=for-the-badge&logo=openjdk&logoColor=white)](https://openjdk.org/projects/jdk/21/)
[![Spring Boot 3.4](https://img.shields.io/badge/Spring%20Boot-3.4-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2024.0-6DB33F?style=for-the-badge&logo=spring&logoColor=white)](https://spring.io/projects/spring-cloud)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?style=for-the-badge&logo=mysql&logoColor=white)](https://www.mysql.com/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-FF6600?style=for-the-badge&logo=rabbitmq&logoColor=white)](https://www.rabbitmq.com/)
[![React](https://img.shields.io/badge/React-19-61DAFB?style=for-the-badge&logo=react&logoColor=black)](https://react.dev/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?style=for-the-badge&logo=docker&logoColor=white)](https://docs.docker.com/compose/)

Log workouts, get personal calorie and macro targets, and receive post-session coaching from
Google Gemini grounded in a sports-science knowledge base (RAG). Six Spring Boot services, three
databases, RabbitMQ and a React dashboard, started with one command.

The code base is written to show the Java and Spring fundamentals behind each feature —
networking and I/O, concurrency, Servlet and Spring MVC internals, Spring core, JPA/Hibernate,
validation and error handling, filters/interceptors/AOP, Spring Security and testing — and the
source comments explain the *why* at each point.

---

## User journey

```
Sign up ─► Sign in ─► Complete profile ─► Log a workout ─► (async) AI recommendation
                                              │
                                              └─► Dashboard: stats, streaks, coaching ─► Activity detail
```

## Architecture

```
                         React dashboard (nginx, :5173)
                                    │  Authorization: Bearer <JWT>
                                    ▼
                       API Gateway (:8080) — Spring Cloud Gateway MVC
                 JWT check · CORS · token-bucket rate limits · request ids
          ┌─────────────────────────┼──────────────────────────┐
          ▼                         ▼                          ▼
   User Service (:8081)     Activity Service (:8082)     AI Service (:8083)
   register / login         sessions, sets, stats        RAG + Gemini coaching
   issues JWTs (HS256)      CSV import/export            long-poll results
          │                         │   outbox ─► RabbitMQ ─► │
          ▼                         ▼                          ▼
     PostgreSQL               MySQL 8                 PostgreSQL + pgvector

   Eureka (:8761) service discovery  ·  Config Server (:8888) central configuration
```

**Every service validates the token itself.** The user service signs a JWT at login; the
gateway *and* each service verify its signature, expiry and issuer with the shared secret and
read the user id from the `sub` claim. No service trusts an identity header, so a request sent
straight to a service port, around the gateway, still needs a valid token.

---

## Features by topic

| Topic | Where to look |
|---|---|
| **Java networking & I/O** | `ServiceHttpClient` — JDK `HttpClient` with connect/request timeouts, streaming JSON, `sendAsync`. `GeminiClient` — REST call with retries, exponential backoff and `Retry-After`. CSV export streamed from a MySQL cursor; CSV import parsed line by line. |
| **Concurrency** | Stats computed by parallel `CompletableFuture`s on a bounded pool. Single-flight profile cache (`ConcurrentHashMap` of futures). `ReentrantReadWriteLock` around the RAG index. Lock-free token bucket and circuit breaker (`AtomicReference` + CAS). Double-checked locking for service tokens. Outbox relay with `SELECT … FOR UPDATE SKIP LOCKED`. |
| **Core Java** | Records everywhere, sealed interfaces (`HttpOutcome`, `CalorieEstimator`, `FitnessException`), pattern-matching `switch` with record deconstruction and guards, enums carrying behaviour, generics, `EnumMap`, no Lombok. |
| **Servlet & Spring MVC internals** | Raw `Filter` vs `OncePerRequestFilter`, `HandlerInterceptor`, custom `HandlerMethodArgumentResolver` (`@CurrentUser`), `ConverterFactory`, `DeferredResult` long polling, `StreamingResponseBody`, `ShallowEtagHeaderFilter`, `ErrorController`. |
| **Spring core** | Constructor injection only (enforced by ArchUnit), `@ConfigurationProperties` records, auto-configuration in `fitness-common`, conditional beans, strategy beans ordered by `@Order`, `ApplicationRunner`, `@Scheduled`, `@Cacheable`. |
| **JPA, Hibernate & databases** | Flyway migrations with `ddl-auto=validate`, `@OneToMany`/`@ManyToOne`/`@ElementCollection` of embeddable records, three different N+1 fixes (entity graph, page-then-fetch-join, `@BatchSize`), `@Version` + ETag optimistic locking, JPQL constructor projections, Specifications, JDBC batching, auditing, `REQUIRES_NEW`. |
| **DTOs, validation & errors** | Validation groups, custom constraints (`@MinimumAge`, `@NotInFuture`, class-level `@ConsistentActivity`), `ValidationMessages.properties`, RFC 7807 `ProblemDetail` everywhere through three layers (advice, filter, `/error`). |
| **Filters, interceptors, AOP & logging** | Correlation id in the MDC, carried gateway → service → RabbitMQ → consumer. `@LogExecutionTime` and `@Auditable` aspects (audit written in its own transaction). |
| **Spring Security** | Stateless resource servers with an HS256 decoder pinned to one algorithm, roles from a `roles` claim, `@PreAuthorize` (owner, `ADMIN`, `SERVICE`), BCrypt (cost 12), login hardened against user enumeration and timing attacks, per-IP login rate limit. |
| **Testing & tooling** | ~250 tests: unit, `@WebMvcTest` slices, `@DataJpaTest`/`@SpringBootTest` against real PostgreSQL and MySQL (Testcontainers), JDK `HttpServer` stubs, concurrency tests, ArchUnit rules. Multi-module Maven, JaCoCo, GitHub Actions. |

### Domain logic

* **Energy targets** — BMR (Mifflin-St Jeor), TDEE, goal-adjusted target with a safety floor
  (1200 kcal women, 1500 kcal men), protein-first macro split.
* **Session energy** — Keytel heart-rate formula when heart rate, weight, age and sex are known,
  otherwise MET × bodyweight × duration. The method used is returned and shown.
* **Streaks** — real consecutive training days, with a grace day.
* **RAG** — heading-aware, token-sized chunks; category filters inside the vector store; a
  calibrated relevance threshold; answers cite their source file. Without a Gemini key a
  deterministic, retrieval-based recommendation is labelled `RETRIEVAL_FALLBACK`.

---

## Quick start

Requires Docker.

```bash
cp .env.example .env
# Edit .env: set JWT_SECRET (openssl rand -base64 48) and the three database passwords.
docker compose up --build
```

Open <http://localhost:5173>, **create an account**, complete your profile and log a session.
The first build takes several minutes; the AI service downloads its embedding model on first start.

Optional settings in `.env`:

| Variable | Effect |
|---|---|
| `GEMINI_API_KEY` | Enables Gemini coaching. Without it, the retrieval fallback is used and no Gemini call is made. |
| `FITNESS_ADMIN_EMAIL` / `FITNESS_ADMIN_PASSWORD` | Creates or promotes an administrator at startup (password ≥ 12 characters). Admins can reindex the knowledge base and search users. |
| `RAG_VECTOR_STORE` | `in-memory` (default) or `pgvector` to persist the index. |

### Endpoints

All browser traffic goes through the gateway on `:8080`.

| | URL |
|---|---|
| Dashboard | http://localhost:5173 |
| API gateway | http://localhost:8080 |
| Eureka | http://localhost:8761 |
| Config server | http://localhost:8888/user-service/default |
| RabbitMQ console | http://localhost:15672 (guest/guest) |

| API | Auth |
|---|---|
| `POST /api/auth/register`, `POST /api/auth/login` | public, rate-limited per IP |
| `GET/PUT /api/users/me`, `GET/POST /api/users/me/measurements` | user |
| `GET /api/admin/users`, `GET /api/admin/users/{id}/audit` | `ADMIN` |
| `POST/GET /api/activities`, `GET/PUT/DELETE /api/activities/{id}` | user (own data only) |
| `GET /api/activities/stats` (ETag), `/export` (CSV), `POST /import` (multipart CSV) | user |
| `GET /api/recommendations/me`, `/activity/{id}?waitSeconds=20` (long poll) | user |
| `GET /api/recommendations/rag/chunks`, `/stats`, `POST /rag/query` | user |
| `POST /api/recommendations/rag/reindex` | `ADMIN` |

Errors are RFC 7807 `application/problem+json` with `errorCode`, `requestId` and, for
validation failures, `fieldErrors`.

---

## Local development

```bash
# Infrastructure
docker compose up -d user-db activity-db ai-db rabbitmq

# Once, and after changing fitness-common: install it so single modules can find it
./mvnw install -DskipTests

# Platform services first: every service loads its configuration from the config server
./mvnw -pl eureka spring-boot:run
./mvnw -pl configserver spring-boot:run

# Then, in any order
./mvnw -pl userservice spring-boot:run
./mvnw -pl activityservice spring-boot:run
./mvnw -pl aiservice spring-boot:run
./mvnw -pl gateway spring-boot:run

# Dashboard
cd fitness-app-frontend && npm install && npm run dev
```

Outside Docker the services use a development JWT secret from the config server; set
`JWT_SECRET` to override it.

### Tests

```bash
./mvnw verify               # everything; database tests need Docker and are skipped without it
./mvnw verify -Pcoverage    # plus JaCoCo reports in */target/site/jacoco
./mvnw -pl activityservice -am test
```

Requires JDK 21 or newer.

---

## Design decisions

* **Shared-secret JWTs (HS256)** instead of an identity provider: one less system to run. The
  trade-off is that every service holding the secret could mint tokens; RS256 (only the user
  service holds the private key, others fetch the public key) is the upgrade path, and the
  decoder bean in `fitness-common` is the one place to change.
* **Transactional outbox** for activity events: the event row is written in the same
  transaction as the activity, then relayed with publisher confirms. Delivery is at least once;
  the AI consumer is idempotent on the activity id.
* **Database per service**: PostgreSQL for users, MySQL for activities, PostgreSQL + pgvector
  for the AI service. No service reads another's tables.
* **Gateway MVC** rather than the reactive gateway, so the edge uses the same servlet filters,
  security and error handling as the services.

---

## 👤 Developer & Contributor Profile

* **Developer:** Pavan Sai Ambala ([@pavansaiambala7](https://github.com/pavansaiambala7))
* **GitHub Profile:** [@pavansaiambala7](https://github.com/pavansaiambala7)
* **Repository:** [https://github.com/pavansaiambala7/fitness-app-microservices](https://github.com/pavansaiambala7/fitness-app-microservices)
