# Fitness Application – Cloud-Native Microservices Platform 🏋️‍♂️⚡

[![Java 17](https://img.shields.io/badge/Java-17-007396?style=for-the-badge&logo=openjdk&logoColor=white)](https://www.oracle.com/java/)
[![Spring Boot 3.4](https://img.shields.io/badge/Spring%20Boot-3.4-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-2024.0-6DB33F?style=for-the-badge&logo=spring&logoColor=white)](https://spring.io/projects/spring-cloud)
[![React.js](https://img.shields.io/badge/React-19-61DAFB?style=for-the-badge&logo=react&logoColor=black)](https://reactjs.org/)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?style=for-the-badge&logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Keycloak](https://img.shields.io/badge/Keycloak-26-4D4D4D?style=for-the-badge&logo=keycloak&logoColor=white)](https://www.keycloak.org/)
[![MySQL](https://img.shields.io/badge/MySQL-8.0-4479A1?style=for-the-badge&logo=mysql&logoColor=white)](https://www.mysql.com/)
[![LangChain4j](https://img.shields.io/badge/LangChain4j-0.36-FF6F61?style=for-the-badge&logo=chainlink&logoColor=white)](https://github.com/langchain4j/langchain4j)
[![Google Gemini AI](https://img.shields.io/badge/Google%20Gemini-AI-4285F4?style=for-the-badge&logo=google&logoColor=white)](https://ai.google.dev/)
[![Docker](https://img.shields.io/badge/Docker-Enabled-2496ED?style=for-the-badge&logo=docker&logoColor=white)](https://www.docker.com/)

A high-throughput, cloud-native microservices platform engineered for real-time fitness metric tracking, activity aggregation, and AI-powered exercise & nutrition recommendations. Built following strict **Database-Per-Service** architecture, **RAG (Retrieval-Augmented Generation)** knowledge retrieval using `pgvector`, and a responsive **React.js dashboard with 5-second real-time metrics auto-refresh**.

---

## 🏛️ System Architecture

![Fitness Application 3D Microservices Architecture](docs/architecture-3d.jpg)

The platform is designed around 6 decoupled, single-responsibility distributed backend services orchestrated via Spring Cloud infrastructure and containerized via Docker Compose:

```
                                   ┌─────────────────────────────────┐
                                   │   React.js Real-time Dashboard  │
                                   │ (5-Second Metric Refresh Loop)  │
                                   └────────────────┬────────────────┘
                                                    │
                                           ┌────────▼────────┐
                                           │  API Gateway    │
                                           │   (Port 8080)   │
                                           └────────┬────────┘
                                                    │
                   ┌────────────────────────────────┼────────────────────────────────┐
                   │                                │                                │
          ┌────────▼────────┐              ┌────────▼────────┐              ┌────────▼────────┐
          │  User Service   │              │  Activity MS    │              │  AI Service     │
          │   (Port 8081)   │              │   (Port 8082)   │              │   (Port 8083)   │
          └────────┬────────┘              └────────┬────────┘              └────────┬────────┘
                   │                                │                                │
          ┌────────▼────────┐              ┌────────▼────────┐              ┌────────▼────────┐
          │  PostgreSQL DB  │              │    MySQL DB     │              │ PostgreSQL +    │
          │(fitness_user_db)│              │(fitness_act_db) │              │ pgvector RAG DB │
          └─────────────────┘              └─────────────────┘              └─────────────────┘
```

---

## 🌟 Key Highlights & Architectural Capabilities

### 1. 6-Service Distributed Backend Architecture
* **[eureka](file:///./eureka)** (Port `8761`): Service Registry and Discovery Server using Netflix Eureka for dynamic client-side load balancing and service lookup.
* **[configserver](file:///./configserver)** (Port `8888`): Centralized Configuration Management Server serving dynamic environment properties via Spring Cloud Config.
* **[gateway](file:///./gateway)** (Port `8080`): Edge Spring Cloud API Gateway handling routing, JWT validation, Bucket4j rate limiting and CORS.
* **[userservice](file:///./userservice)** (Port `8081`): Manages user identity, body metrics, calorie targets, and goal preferences.
* **[activityservice](file:///./activityservice)** (Port `8082`): Handles workout session tracking, exercise logging, and real-time live performance statistics calculation.
* **[aiservice](file:///./aiservice)** (Port `8083`): AI Recommendation Engine integrating **LangChain4j**, **Google Gemini AI**, and **pgvector RAG**.

### 2. Database-Per-Service Isolation

Each microservice owns its datastore. Nothing reaches across a boundary with SQL.

| Microservice | Store | Database | Holds |
|---|---|---|---|
| **User Service** | PostgreSQL 16 | `fitness_user_db` | Identity, body metrics, goals |
| **Activity Service** | MySQL 8.0 | `fitness_activity_db` | Sessions, duration, energy, telemetry |
| **AI Service** | MongoDB 7 | `fitness_ai_db` | Generated recommendations |
| **AI Service (RAG)** | PostgreSQL + pgvector | `fitness_vector_db` | Knowledge-base embeddings (optional; in-memory by default) |

### 3. Real Fitness Domain Logic

The numbers are computed, not stubbed.

**Energy targets** (`userservice`, `NutritionCalculator`) — BMR from the
Mifflin-St Jeor equation, TDEE from an activity multiplier, and a goal-adjusted
calorie target with a hard safety floor (1200 kcal for women, 1500 for men) that
a deficit can never push through. Macros are allocated protein-first at a
per-kilogram target set by the goal, fat at 25% of energy with a 0.5 g/kg floor,
carbohydrate from the remainder.

**Session energy** (`activityservice`, `CalorieCalculator`) — when the client
does not supply a calorie figure it is estimated from the standard MET equation,
`kcal = MET × 3.5 × bodyweight_kg / 200 × minutes`, using MET values from the
Compendium of Physical Activities and the user's real bodyweight fetched from the
user service. Estimated figures are flagged in the response (`caloriesEstimated`)
and marked in the UI, so a model-derived number is never shown as a measurement.

**Intensity** is derived from average heart rate as a fraction of age-predicted
HRmax when a reading is present, and from the activity's own demand profile when
it is not.

**Streaks** are real consecutive training days, computed from distinct session
dates, with a grace day so a streak does not appear broken every morning.

### 4. Retrieval-Augmented Generation

The RAG pipeline is the part most worth reading:

* **Structure-aware chunking.** Documents are split on their markdown headings
  first, then recursively within each section. A chunk therefore never spans two
  unrelated topics — a chunk that is half hydration and half deload weeks embeds
  to a point near neither.
* **Token-accurate sizing.** Chunk size is measured in WordPiece tokens using the
  embedding model's own tokenizer, not characters. `all-MiniLM-L6-v2` has a
  256-token window and truncates silently past it, so a character-sized chunk can
  lose its tail from the vector with no error anywhere. A test asserts that no
  chunk in the corpus exceeds the window.
* **Contextual headers.** Each chunk is prefixed with `Document > Section`, which
  is embedded with the body and measurably improves matching for short queries.
* **Metadata filter pushdown.** Category filtering happens inside the vector
  store, so "top 4 DIET chunks" searches the DIET subset. Filtering after
  retrieval returns nothing whenever the global top-k happens to be all one
  category.
* **Calibrated threshold.** LangChain4j reports `relevance = (cosine + 1) / 2`,
  so a threshold of 0.5 means cosine 0 and filters nothing. The default is 0.65
  (cosine 0.30). `/rag/query` returns both numbers so the threshold can be tuned
  against real queries.
* **Idempotent ingestion.** Reindexing clears the store before rebuilding, so
  repeated calls do not accumulate duplicate vectors that crowd out the top-k.
* **Grounded prompting.** The coach prompt instructs the model to cite its source
  file and to say when the passages do not cover something rather than inventing
  a figure — the failure mode that actually matters for nutrition advice.
* **Honest provenance.** Every recommendation records `generatedBy`
  (`GEMINI_RAG` or `RETRIEVAL_FALLBACK`) and `ragGrounded`. When the model is
  unavailable the service serves a deterministic, formula-based recommendation
  and the UI labels it as such rather than passing it off as AI output.

Inspect any of this live through the **Knowledge base** dialog in the dashboard,
or directly:

```bash
GET  /api/recommendations/rag/stats      # chunk counts, token stats, thresholds
GET  /api/recommendations/rag/chunks     # every indexed chunk with its metadata
POST /api/recommendations/rag/query      # semantic search with scores
POST /api/recommendations/rag/reindex    # rebuild the index
```

### 5. Edge Concerns

* **Authentication** — Keycloak (OIDC + PKCE). The gateway is an OAuth2 resource
  server; it derives the user id from the **validated** JWT and overwrites any
  inbound `X-User-ID` header, so a client cannot impersonate another user by
  setting one.
* **Rate limiting** — Bucket4j token buckets at the gateway, keyed on the
  authenticated subject rather than IP (everyone behind one NAT shares an IP).
  Per-route tiers give expensive endpoints their own budget: reindex is capped at
  2 per 5 minutes, vector search at 20/min, writes at 30/min. Responses carry
  `X-RateLimit-Remaining` and `Retry-After`.
* **CORS** — configured once, in `SecurityConfig`. Two active CORS sources emit
  duplicate `Access-Control-Allow-Origin` headers and the browser rejects the
  response.
* **Error handling** — three layers, so no request can escape with a response the
  client cannot parse. Every one produces the same `ApiError` body; internal
  detail is logged, never returned.

  | Layer | Class | Catches |
  |---|---|---|
  | Handler | `GlobalExceptionHandler` (`@RestControllerAdvice`) | Anything thrown once a request reaches a controller |
  | **Middleware** | `ErrorHandlingFilter` (`@Order(HIGHEST_PRECEDENCE)`) | Anything thrown in the servlet filter chain — invisible to advice, which only runs after the DispatcherServlet has routed |
  | Container | `ApiErrorController` (`ErrorController`) | `/error` dispatches that reach neither: malformed request lines, `sendError()`, failures during response writing |

  The reactive gateway uses `GlobalErrorWebExceptionHandler` (`@Order(-2)`) for
  all three at once, since it has no controllers — every error there comes from
  security, rate limiting, routing or a dead upstream.

  The advices extend `ResponseEntityExceptionHandler` rather than declaring a
  bare `@ExceptionHandler(Exception.class)`. That detail matters: the advice
  resolver runs ahead of `DefaultHandlerExceptionResolver`, so a catch-all
  silently converts the framework's own 404, 405 and 415 into 500. There are
  tests pinning each of those status codes.

  Validation failures come back as `400` with per-field messages; a missing
  recommendation is `202` (still generating), not an error.
* **Messaging** — the AI consumer is bound to a dead-letter queue with bounded
  retries. Without one, a message the consumer cannot process is redelivered
  forever and pins a thread.

### 6. React Dashboard

* Real Keycloak sign-in; no placeholder token and no hardcoded user id.
* A 15-second poll for stats and sessions; recommendations are fetched on mount
  and after logging a session, because each one costs a model call.
* Failures surface as messages. The API layer no longer returns fabricated data
  on error, which is what previously made a completely unreachable backend look
  like a working dashboard.
* A profile page for the body metrics that drive every calculation above.

---

## 🛠️ Technology Stack

```
├── Backend:        Java 17, Spring Boot 3.4.3, Spring Cloud 2024.0.0
├── Infrastructure: Netflix Eureka, Spring Cloud Gateway, Spring Cloud Config
├── Security:       Keycloak 26 (OIDC/PKCE), Spring Security OAuth2 Resource Server
├── Rate limiting:  Bucket4j 8.10
├── AI / RAG:       LangChain4j 0.36.2, all-MiniLM-L6-v2 (local ONNX), Gemini 1.5 Flash, pgvector
├── Messaging:      Spring AMQP / RabbitMQ (with DLQ)
├── Persistence:    Spring Data JPA + Hibernate, PostgreSQL, MySQL, MongoDB
├── Frontend:       React 19 (Vite 6), Material-UI 6, Redux Toolkit, Axios
└── Packaging:      Docker multi-stage builds, Docker Compose
```

---

## 🐳 Quick Start

```bash
cp .env.example .env          # optional: set GEMINI_API_KEY for live AI
docker compose up --build
```

That brings up 6 services, 4 datastores, RabbitMQ, Keycloak (realm auto-imported)
and the frontend. First build takes a few minutes; the AI service also downloads
the embedding model on first run.

Sign in at `http://localhost:5173` with the seeded demo account:

```
demo@fitness.local / demo1234
```

Without a `GEMINI_API_KEY` everything still works — recommendations come from the
retrieval-grounded fallback and are labelled `RETRIEVAL_FALLBACK`.

### 📍 Endpoints

| Service | URL |
|---|---|
| **React Dashboard** | `http://localhost:5173` |
| **API Gateway** | `http://localhost:8080` |
| **Keycloak** | `http://localhost:8181` (admin/admin) |
| **Eureka** | `http://localhost:8761` |
| **Config Server** | `http://localhost:8888` |
| **User Service** | `http://localhost:8081/api/users` |
| **Activity Service** | `http://localhost:8082/api/activities` |
| **AI Service** | `http://localhost:8083/api/recommendations` |
| **RabbitMQ Console** | `http://localhost:15672` (guest/guest) |

All application traffic should go through the gateway on `:8080`. The direct
service ports are exposed for debugging only — they carry no authentication.

---

## 📦 Local Development

Order matters: every service resolves its configuration from the config server at
startup and fails fast if it cannot reach it.

```bash
# 1. Infrastructure
docker compose up -d postgres-user-db mysql-activity-db mongo-ai-db \
                     pgvector-ai-db rabbitmq keycloak

# 2. Platform services, in this order
cd eureka        && ./mvnw spring-boot:run
cd configserver  && ./mvnw spring-boot:run

# 3. Application services (any order)
cd userservice     && ./mvnw spring-boot:run
cd activityservice && ./mvnw spring-boot:run
cd aiservice       && ./mvnw spring-boot:run
cd gateway         && ./mvnw spring-boot:run

# 4. Frontend
cd fitness-app-frontend && npm install && npm run dev
```

### Tests

```bash
cd userservice     && ./mvnw test   # BMR/TDEE/macro maths
cd activityservice && ./mvnw test   # MET calorie maths, streak logic
cd aiservice       && ./mvnw test   # chunking + retrieval against the real model
```

The AI tests load the real embedding model and run genuine similarity queries
against the real knowledge base, so they take a few seconds.

---

## ⚙️ Configuration

Everything is environment-overridable; see `.env.example`. The settings most
worth knowing:

| Variable | Default | Effect |
|---|---|---|
| `GEMINI_API_KEY` | `demo-api-key` | Unset means the retrieval fallback is always used |
| `RAG_VECTOR_STORE` | `in-memory` | `pgvector` persists the index across restarts |
| `RAG_MIN_RELEVANCE` | `0.65` | Retrieval floor; 0.5 means cosine 0 and filters nothing |
| `RATE_LIMIT_ENABLED` | `true` | Gateway token buckets |
| `CORS_ALLOWED_ORIGINS` | `localhost:5173,3000` | Browser origins allowed through the gateway |
| `KEYCLOAK_ISSUER_URI` | `localhost:8181/realms/fitness-oauth2` | Must match the issuer the browser uses |

---

## 👤 Developer & Contributor Profile

* **Developer:** Pavan Sai Ambala ([@pavansaiambala7](https://github.com/pavansaiambala7))
* **GitHub Profile:** [@pavansaiambala7](https://github.com/pavansaiambala7)  
* **Repository:** [https://github.com/pavansaiambala7/fitness-app-microservices](https://github.com/pavansaiambala7/fitness-app-microservice)


