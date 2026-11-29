# MCP Server Backend Integration Specification — `gestion-equipement`

> **Source baseline:** Spring Boot `4.0.7` / Java `17` REST API (`com.quincaillerie.gestion_equipement`), documented directly from source code and verified against the exported [openapi.json](./openapi.json) (`25` paths, `42` operations, `29` schemas).

---

## 1. Overview

`gestion-equipement` is a REST backend for a hardware store (*quincaillerie*) and machinery rental/sales business. It manages equipment categories, machinery assets (with serial numbers, daily rental rates, deposits, and maintenance states), hardware stock items (quantities, units, reorder thresholds, barcodes), individual and corporate clients, employees, machine rentals (with date-overlap detection, pricing, returns, and late penalties), multi-line sales (with server-side pricing and stock updates), and an immutable audit log.

An MCP server sits in front of this API as a typed tool layer so an LLM agent can answer operational questions (e.g., low-stock alerts, overdue rentals, machine availability for future dates, customer history, sales totals) and, when authorized and confirmed by a human, execute workflows such as booking/returning/cancelling rentals, recording/cancelling sales, toggling machine maintenance, or registering clients.

---

## 2. Connection and Configuration

- **Default Base URL:** `http://localhost:8080` (`server.port` is not overridden in `application.properties`, so Spring Boot uses Tomcat default `8080`).
- **Swagger UI URL:** `http://localhost:8080/swagger-ui.html` (`springdoc.swagger-ui.path=/swagger-ui.html`).
- **OpenAPI 3.1 JSON URL:** `http://localhost:8080/v3/api-docs` (`springdoc.api-docs.path=/v3/api-docs`). An exported copy is included at `openapi.json` in the repository root.

### MCP Server Environment Variables

| Variable | Required | Example Placeholder Value | Purpose |
| :--- | :---: | :--- | :--- |
| `API_BASE_URL` | Yes | `http://localhost:8080` | Base URL of the `gestion-equipement` API (no trailing slash) |
| `API_EMAIL` | Yes | `agent-ro@quincaillerie.tn` | Employee email used by the MCP server to obtain a JWT |
| `API_PASSWORD` | Yes | `<EMPLOYEE_PASSWORD>` | Employee password sent to `POST /api/auth/login` |
| `REQUEST_TIMEOUT_MS` | No | `10000` | HTTP client timeout per backend request |

### CORS Note

`SecurityConfig` enables CORS via `CorsConfigurationSource`:
- **Allowed origin patterns:** `${CORS_ALLOWED_ORIGINS:http://localhost:4200}` (comma-separated).
- **Allowed methods:** `GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `OPTIONS`.
- **Allowed headers:** `Authorization`, `Content-Type`, `Accept`, `Origin`.
- **Exposed headers:** `Authorization`.
- **Credentials:** `true`.

CORS is enforced only by web browsers and **does not affect server-to-server HTTP requests** from an MCP server.

---

## 3. Authentication

### Login Endpoint

- **Request:** `POST /api/auth/login` (`Content-Type: application/json`, no `Authorization` header required)

```json
{
  "email": "agent-ro@quincaillerie.tn",
  "motDePasse": "<EMPLOYEE_PASSWORD>"
}
```

- **Response (`200 OK`):**

```json
{
  "token": "<JWT_ACCESS_TOKEN>",
  "nom": "Agent Lecture Seule",
  "role": "LECTURE_SEULE"
}
```

### Sending the Token

Attach the JWT on every protected request via the HTTP header:

```text
Authorization: Bearer <JWT_ACCESS_TOKEN>
```

`JwtAuthFilter` checks that the header starts with `"Bearer "`, validates the HMAC-SHA signature (`jwt.secret`) and expiration (`claims.getExpiration().after(new Date())`), extracts the `subject` (which is the employee's `email`), and loads authorities (`ROLE_<RoleEmploye>`).

### Token Lifetime & Expiry Handling

- **Lifetime:** Configured on the backend by `jwt.expiration-ms=${JWT_EXPIRATION_MS}` (in milliseconds). There is **no default value** in `application.properties` (the backend `.env` / environment must set it; example in `README.md` is `86400000` ms = 24 hours).
- **On missing, invalid, or expired token:** Spring Security invokes `RestAuthenticationEntryPoint` and returns `401 Unauthorized`:

```json
{
  "timestamp": "2026-11-26T16:15:00.123456",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentification requise ou jeton invalide/expire",
  "details": null
}
```

### Recommended Token Strategy for the MCP Server

1. Log in once (at startup or lazily on the first tool call) using `POST /api/auth/login`.
2. Cache the returned `token` in memory.
3. On any `401 Unauthorized` response from a non-login endpoint, clear the cached token, call `POST /api/auth/login` once to obtain a fresh JWT, and retry the request once. Do not loop infinitely if login itself fails (`401` with `"Email ou mot de passe incorrect"`).

### Seed Accounts (`DataInitializer`)

When the backend runs with `app.seed.enabled=true` (`APP_SEED_ENABLED=true`) and the `employe` table is empty, `DataInitializer` creates 5 accounts (all initialized with the same seed password; change passwords in any shared/production environment):

| Email | Role | Recommended Use |
| :--- | :--- | :--- |
| `agent-ro@quincaillerie.tn` | `LECTURE_SEULE` | **Best fit for a read-only MCP agent** (strictly `GET` on business data; cannot mutate anything or read `/api/employes` or `/api/audit-logs`) |
| `comptable@quincaillerie.tn` | `COMPTABLE` | Read-only business access + read access to `/api/audit-logs` |
| `agent@quincaillerie.tn` | `AGENT` | Front-desk operations: reads + writes on clients, rentals, and sales |
| `magasinier@quincaillerie.tn` | `MAGASINIER` | Warehouse/inventory operations: reads + writes on categories, machines (including maintenance), and hardware articles |
| `admin@quincaillerie.tn` | `ADMINISTRATEUR` | Full access to all endpoints including `/api/employes/**` and `/api/audit-logs/**` |

---

## 4. Roles and Permission Matrix

Derived directly from `SecurityConfig.filterChain(HttpSecurity)`.
Note: `@EnableMethodSecurity` is enabled on `SecurityConfig`, but **zero** `@PreAuthorize`, `@Secured`, or `@RolesAllowed` annotations are used on any controller or service method. All authorization is enforced via HTTP route/method matchers in `SecurityConfig`.

| Endpoint Group | HTTP Methods | `ADMINISTRATEUR` | `MAGASINIER` | `AGENT` | `COMPTABLE` | `LECTURE_SEULE` | Unauthenticated |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| `/api/auth/**` | `POST` | Allowed | Allowed | Allowed | Allowed | Allowed | Allowed |
| `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | Allowed |
| `/api/categories/**` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | `401` |
| `/api/categories/**` | `POST`, `PUT`, `DELETE` | Allowed | Allowed | `403` | `403` | `403` | `401` |
| `/api/machines/**` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | `401` |
| `/api/machines/**` | `POST`, `PUT`, `DELETE` | Allowed | Allowed | `403` | `403` | `403` | `401` |
| `/api/articles-quincaillerie/**` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | `401` |
| `/api/articles-quincaillerie/**` | `POST`, `PUT`, `DELETE` | Allowed | Allowed | `403` | `403` | `403` | `401` |
| `/api/clients/**` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | `401` |
| `/api/clients/**` | `POST`, `PUT`, `DELETE` | Allowed | `403` | Allowed | `403` | `403` | `401` |
| `/api/locations/**` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | `401` |
| `/api/locations/**` | `POST` | Allowed | `403` | Allowed | `403` | `403` | `401` |
| `/api/ventes/**` | `GET` | Allowed | Allowed | Allowed | Allowed | Allowed | `401` |
| `/api/ventes/**` | `POST` | Allowed | `403` | Allowed | `403` | `403` | `401` |
| `/api/employes/**` | `GET`, `POST`, `PUT`, `DELETE` | Allowed | `403` | `403` | `403` | `403` | `401` |
| `/api/audit-logs/**` | `GET` | Allowed | `403` | `403` | Allowed | `403` | `401` |
| `/api/audit-logs/**` | `POST`, `PUT`, `PATCH`, `DELETE` | N/A (`404`/`405` or `403`) | `403` | `403` | `403` | `403` | `401` |

---

## 5. Global Conventions

### Pagination (`PageResponseDTO<T>` & `PaginationUtils`)

All primary collection `GET` endpoints return `PageResponseDTO<T>` (except the two legacy category lookup endpoints `/api/categories/nom/{nom}` and `/api/categories/desc/{description}`, which return `List<CategorieResponseDTO>`).

| Field | Type | Description |
| :--- | :--- | :--- |
| `content` | `array<T>` | Items on the current page |
| `page` | `integer` | Zero-based current page index |
| `size` | `integer` | Effective page size |
| `totalElements` | `long` | Total matching records across all pages |
| `totalPages` | `integer` | Total pages available |
| `last` | `boolean` | `true` if this is the final page |

- **Query parameters:** `page` (optional `Integer`), `size` (optional `Integer`).
- **Defaults & clamping (`PaginationUtils.toPageable`):**
  - `page` defaults to `0` if `null` or `< 0`.
  - `size` defaults to `20` if `null` or `<= 0`.
  - `size` is silently clamped to max `100` (`Math.min(size, 100)`).
- **Default sorting (fixed per service, not client-configurable):**
  - `categories`, `machines`, `articles-quincaillerie`, `clients`, `employes`: `nom ASC`
  - `locations`: `dateDebut DESC`
  - `ventes`: `date DESC`
  - `audit-logs`: `timestamp DESC`

### Error Format (`ErrorResponseDTO`)

All errors (validation, business rules, auth, 404, 409, 500) share `ErrorResponseDTO`:

| Field | Type | Nullable | Description |
| :--- | :--- | :---: | :--- |
| `timestamp` | `string` (`LocalDateTime` ISO-8601) | No | Server timestamp when error occurred |
| `status` | `integer` | No | HTTP status code |
| `error` | `string` | No | Short HTTP reason phrase |
| `message` | `string` | No | Human-readable error message (French) |
| `details` | `array<string>` | Yes | Field-level validation messages (`"<field>: <message>"`), otherwise `null` |

#### Exception-to-HTTP Mapping & Real Examples

- **`400 Bad Request`** — `MethodArgumentNotValidException`, `InvalidClientDataException`, `VenteInvalideException`, `BusinessRuleException`, `IllegalArgumentException`, `HttpMessageNotReadableException`, `MethodArgumentTypeMismatchException`:

```json
{
  "timestamp": "2026-11-26T16:15:10.421",
  "status": 400,
  "error": "Validation Failed",
  "message": "Un ou plusieurs champs sont invalides",
  "details": [
    "nom: Le nom est obligatoire",
    "prixVenteHT: Le prix de vente doit etre positif"
  ]
}
```

- **`401 Unauthorized`** — `RestAuthenticationEntryPoint` (missing/invalid/expired JWT) or `BadCredentialsException` / `AuthenticationException` on login:

```json
{
  "timestamp": "2026-11-26T16:15:22.104",
  "status": 401,
  "error": "Unauthorized",
  "message": "Authentification requise ou jeton invalide/expire",
  "details": null
}
```

- **`403 Forbidden`** — `RestAccessDeniedHandler` (authenticated user lacks required role):

```json
{
  "timestamp": "2026-11-26T16:15:35.891",
  "status": 403,
  "error": "Forbidden",
  "message": "Vous n'avez pas les droits necessaires pour effectuer cette action",
  "details": null
}
```

- **`404 Not Found`** — `ResourceNotFoundException`:

```json
{
  "timestamp": "2026-11-26T16:15:48.203",
  "status": 404,
  "error": "Not Found",
  "message": "Machine introuvable avec id: 11111111-1111-1111-1111-111111111111",
  "details": null
}
```

- **`409 Conflict`** — `ConflictException`, `MachineIndisponibleException`, `DataIntegrityViolationException`:

```json
{
  "timestamp": "2026-11-26T16:16:02.517",
  "status": 409,
  "error": "Conflict",
  "message": "La machine 'Betonniere 350L' est deja reservee ou louee sur la periode demandee",
  "details": null
}
```

- **`500 Internal Server Error`** — Unhandled `Exception`:

```json
{
  "timestamp": "2026-11-26T16:16:15.004",
  "status": 500,
  "error": "Internal Server Error",
  "message": "Une erreur inattendue est survenue",
  "details": null
}
```

### Data Formats

- **IDs:** UUID v4 strings (`java.util.UUID`, generated via `GenerationType.UUID`).
- **Dates:**
  - `LocalDate`: ISO-8601 date string `YYYY-MM-DD` (e.g., `"2026-11-26"`).
  - `LocalDateTime`: ISO-8601 date-time string without offset (e.g., `"2026-11-26T16:15:00"` or with fractional seconds).
- **Monetary amounts & rounding:** Stored as `Double`. Computed totals (`LocationService` and `VenteService`) are rounded to 2 decimal places using `Math.round(value * 100) / 100.0`. Currency is Tunisian Dinar (`DT`) by domain convention (no currency field is stored in the API).
- **Null handling:** Optional fields (e.g. `description`, `dateRetour`, `details`) are serialized as `null` when unset.
- **Search case sensitivity:**
  - `search` query params on `categories`, `machines`, `articles-quincaillerie`, `clients`, `employes`, `audit-logs` (`actorEmail`), and `/api/categories/desc/{description}` are **case-insensitive substring matches** (`LOWER(col) LIKE '%term%'`).
  - `entityType` and `action` on `audit-logs` are **case-insensitive exact matches** (uppercased before comparison).
  - `GET /api/categories/nom/{nom}` uses Spring Data `findCategoriesByNom(nom)` (exact match; case sensitivity depends on database collation, e.g. case-sensitive in PostgreSQL).

### Enumerations

| Enum | Exact Values |
| :--- | :--- |
| `EtatEquipement` | `DISPONIBLE`, `LOUE`, `VENDU`, `EN_MAINTENANCE`, `AFFECTE`, `RETIRE` |
| `RoleEmploye` | `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE` |
| `TypeClient` | `PARTICULIER`, `ENTREPRISE` |
| `StatutLocation` | `EN_COURS`, `TERMINEE`, `ANNULEE` |
| `StatutVente` | `VALIDEE`, `ANNULEE` |
| `ModeLivraison` | `LIVRAISON`, `RETRAIT` |
| `ModePaiement` | `ESPECES`, `CHEQUE`, `VIREMENT`, `CARTE` |

---

## 6. Endpoint Catalog

Total controller methods documented below: **42** across **9** controllers (`auth`: 1, `categories`: 7, `machines`: 8, `articles-quincaillerie`: 6, `clients`: 5, `employes`: 5, `locations`: 5, `ventes`: 4, `audit-logs`: 1).

---

### 6.1 AuthController (`/api/auth`)

#### `POST /api/auth/login`
- **Purpose:** Authenticate an employee by email and password and issue a signed JWT.
- **Allowed roles:** Public (`permitAll`).
- **Path / Query params:** None.
- **Request body (`LoginRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `email` | `string` | Yes | `@NotBlank` |
| `motDePasse` | `string` | Yes | `@NotBlank` |

```json
{
  "email": "agent-ro@quincaillerie.tn",
  "motDePasse": "<EMPLOYEE_PASSWORD>"
}
```

- **Response body (`200 OK`, `LoginResponseDTO`):**

| Field | Type | Description |
| :--- | :--- | :--- |
| `token` | `string` | Signed JWT (`subject` = employee email) |
| `nom` | `string` | Employee full name |
| `role` | `RoleEmploye` | Employee role |

```json
{
  "token": "<JWT_ACCESS_TOKEN>",
  "nom": "Agent Lecture Seule",
  "role": "LECTURE_SEULE"
}
```

- **Possible errors:** `400` (missing/blank fields), `401` (invalid email or password: `"Email ou mot de passe incorrect"`).
- **Business rules & side effects:** Verifies password via BCrypt `AuthenticationManager`; writes an `AuditLog` entry with `action="LOGIN"`, `entityType="AUTH"`, `actorEmail`, `actorRole="ROLE_<ROLE>"`.

---

### 6.2 CategorieController (`/api/categories`)

#### `GET /api/categories`
- **Purpose:** List categories with optional case-insensitive search and pagination.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `search` | `string` | No | `null` | Case-insensitive substring match against `nom` or `description` |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<CategorieResponseDTO>` sorted by `nom ASC`.

```json
{
  "content": [
    {
      "id": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
      "nom": "Outillage electrique",
      "description": "Perceuses, meuleuses et scies"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `401` (unauthenticated).
- **Business rules & side effects:** Read-only.

#### `GET /api/categories/{id}`
- **Purpose:** Retrieve a single category by UUID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`, `CategorieResponseDTO`):**

| Field | Type | Description |
| :--- | :--- | :--- |
| `id` | `UUID` | Category ID |
| `nom` | `string` | Category name |
| `description` | `string` (nullable) | Category description |

```json
{
  "id": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "nom": "Outillage electrique",
  "description": "Perceuses, meuleuses et scies"
}
```

- **Possible errors:** `400` (invalid UUID), `401`, `404` (`ResourceNotFoundException`).
- **Business rules & side effects:** Read-only.

#### `GET /api/categories/nom/{nom}`
- **Purpose:** Find categories matching an exact name.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `nom` (`string`, required).
- **Response body (`200 OK`):** Unpaginated `array<CategorieResponseDTO>`.

```json
[
  {
    "id": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
    "nom": "Outillage electrique",
    "description": "Perceuses, meuleuses et scies"
  }
]
```

- **Possible errors:** `401`.
- **Business rules & side effects:** Read-only; exact match via `findCategoriesByNom(nom)`.

#### `GET /api/categories/desc/{description}`
- **Purpose:** Find categories whose description contains a substring (case-insensitive).
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `description` (`string`, required).
- **Response body (`200 OK`):** Unpaginated `array<CategorieResponseDTO>`.
- **Possible errors:** `401`.
- **Business rules & side effects:** Read-only; substring match via `findCategoriesByDescriptionContainingIgnoreCase`.

#### `POST /api/categories`
- **Purpose:** Create a new equipment category.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Request body (`CategorieRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `nom` | `string` | Yes | `@NotBlank(message = "Le nom est obligatoire")` |
| `description` | `string` | No | None |

```json
{
  "nom": "Engins de chantier",
  "description": "Betonnieres, compacteurs et groupes electrogenes"
}
```

- **Response body (`201 Created`):** `CategorieResponseDTO`.
- **Possible errors:** `400` (validation), `401`, `403`, `409` (`ConflictException` if `findCategoriesByNom(dto.getNom())` is non-empty).
- **Business rules & side effects:** Saves `Categorie`; writes `AuditLog` (`action="CREATE"`, `entityType="CATEGORIE"`).

#### `PUT /api/categories/{id}`
- **Purpose:** Update an existing category's name and description.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Request body (`CategorieRequestDTO`):** Same as `POST /api/categories`.
- **Response body (`200 OK`):** `CategorieResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404`.
- **Business rules & side effects:** Updates entity; writes `AuditLog` (`action="UPDATE"`, `entityType="CATEGORIE"`). Note: `update` does not check for duplicate category names.

#### `DELETE /api/categories/{id}`
- **Purpose:** Delete a category by ID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`204 No Content`):** Empty.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`DataIntegrityViolationException` if referenced by existing equipment).
- **Business rules & side effects:** Deletes `Categorie`; writes `AuditLog` (`action="DELETE"`, `entityType="CATEGORIE"`).

---

### 6.3 MachineController (`/api/machines`)

#### `GET /api/machines`
- **Purpose:** List, filter (by state, search term, category, or date-range availability), and paginate machines.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `etat` | `EtatEquipement` | No | `null` | Filter by exact machine state (`DISPONIBLE`, `LOUE`, `EN_MAINTENANCE`, `VENDU`, `RETIRE`, `AFFECTE`) |
| `search` | `string` | No | `null` | Case-insensitive match on `nom`, `marque`, `modele`, `numeroSerie`, or `categorie.nom` |
| `categorieId` | `UUID` | No | `null` | Filter by category UUID |
| `availableFrom` | `LocalDate` (`YYYY-MM-DD`) | No* | `null` | Start of availability window (*must be paired with `availableTo`) |
| `availableTo` | `LocalDate` (`YYYY-MM-DD`) | No* | `null` | End of availability window (*must be `>= availableFrom`) |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<MachineResponseDTO>` sorted by `nom ASC`.

```json
{
  "content": [
    {
      "id": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
      "nom": "Betonniere 350L",
      "description": "Betonniere thermique moteur Honda",
      "marque": "Altrad",
      "modele": "B350",
      "prixVenteHT": 4200.0,
      "tauxTVA": 19.0,
      "etat": "DISPONIBLE",
      "categorieId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
      "categorieNom": "Engins de chantier",
      "numeroSerie": "ALT-2026-001",
      "prixLocationJourHT": 85.0,
      "dateAcquisition": "2026-01-15",
      "intervalleMaintenanceJours": 90,
      "caution": 600.0
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400` (if only one of `availableFrom`/`availableTo` is provided, or `availableTo < availableFrom`, or invalid enum/date/UUID), `401`.
- **Business rules & side effects:** When `availableFrom` and `availableTo` are provided, restricts `etat` to `IN (DISPONIBLE, LOUE)` and excludes machines with overlapping `EN_COURS` rentals (including unreturned overdue rentals blocking today).

#### `GET /api/machines/{id}`
- **Purpose:** Retrieve a single machine by UUID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`):** `MachineResponseDTO`.
- **Possible errors:** `400`, `401`, `404`.
- **Business rules & side effects:** Read-only.

#### `GET /api/machines/{id}/disponibilite`
- **Purpose:** Check if a specific machine is available for rental across a given date range.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `dateDebut` | `LocalDate` (`YYYY-MM-DD`) | Yes | — | Start date of period to check |
| `dateFin` | `LocalDate` (`YYYY-MM-DD`) | Yes | — | End date of period to check (`>= dateDebut`) |

- **Response body (`200 OK`, `MachineDisponibiliteDTO`):**

| Field | Type | Description |
| :--- | :--- | :--- |
| `machineId` | `UUID` | Machine ID |
| `machineNom` | `string` | Machine name |
| `etatActuel` | `EtatEquipement` | Current equipment state |
| `dateDebut` | `LocalDate` | Checked start date |
| `dateFin` | `LocalDate` | Checked end date |
| `disponible` | `boolean` | `true` if free on the requested range |
| `raison` | `string` | Explanation (state block, overlap block, or available) |

```json
{
  "machineId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
  "machineNom": "Betonniere 350L",
  "etatActuel": "LOUE",
  "dateDebut": "2026-12-01",
  "dateFin": "2026-12-03",
  "disponible": true,
  "raison": "Machine disponible sur la periode demandee"
}
```

- **Possible errors:** `400` (`dateFin < dateDebut` or missing/invalid params), `401`, `404`.
- **Business rules & side effects:** Returns `disponible: false` if `etat` is `VENDU`, `RETIRE`, or `EN_MAINTENANCE`, or if an `EN_COURS` rental overlaps `[dateDebut, dateFin]` (with unreturned overdue rentals blocking through `today`).

#### `POST /api/machines`
- **Purpose:** Register a new machine in the inventory.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Request body (`MachineRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `nom` | `string` | Yes | `@NotBlank` |
| `description` | `string` | No | None |
| `marque` | `string` | No | None |
| `modele` | `string` | No | None |
| `prixVenteHT` | `number` (`Double`) | Yes | `@NotNull`, `@Positive` |
| `tauxTVA` | `number` (`Double`) | Yes | `@NotNull` |
| `categorieId` | `UUID` | Yes | `@NotNull` |
| `numeroSerie` | `string` | No | Unique at DB level (`409` on duplicate) |
| `prixLocationJourHT` | `number` (`Double`) | No* | `@Positive` (*nullable in DTO, **required `NOT NULL` at DB column level** — always send a positive value) |
| `dateAcquisition` | `LocalDate` (`YYYY-MM-DD`) | No | None |
| `intervalleMaintenanceJours` | `integer` | No | None |
| `caution` | `number` (`Double`) | No | None |

```json
{
  "nom": "Betonniere 350L",
  "description": "Betonniere thermique moteur Honda",
  "marque": "Altrad",
  "modele": "B350",
  "prixVenteHT": 4200.0,
  "tauxTVA": 19.0,
  "categorieId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "numeroSerie": "ALT-2026-001",
  "prixLocationJourHT": 85.0,
  "dateAcquisition": "2026-01-15",
  "intervalleMaintenanceJours": 90,
  "caution": 600.0
}
```

- **Response body (`201 Created`):** `MachineResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404` (category not found), `409` (duplicate `numeroSerie` or DB constraint).
- **Business rules & side effects:** Always initializes `etat = DISPONIBLE`; writes `AuditLog` (`action="CREATE"`, `entityType="MACHINE"`).

#### `PUT /api/machines/{id}`
- **Purpose:** Update an existing machine's attributes and category.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Request body (`MachineRequestDTO`):** Same as `POST /api/machines`.
- **Response body (`200 OK`):** `MachineResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404` (machine or category not found), `409` (duplicate `numeroSerie`).
- **Business rules & side effects:** Preserves current `etat`; writes `AuditLog` (`action="UPDATE"`, `entityType="MACHINE"`).

#### `POST /api/machines/{id}/maintenance`
- **Purpose:** Transition a `DISPONIBLE` machine to `EN_MAINTENANCE`.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Request body:** None.
- **Response body (`200 OK`):** `MachineResponseDTO` with `etat = "EN_MAINTENANCE"`.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`ConflictException` if `etat != DISPONIBLE`).
- **Business rules & side effects:** `@Transactional`; transitions `DISPONIBLE -> EN_MAINTENANCE`; writes `AuditLog` (`action="MAINTENANCE"`, `entityType="MACHINE"`).

#### `POST /api/machines/{id}/fin-maintenance`
- **Purpose:** Return a machine from `EN_MAINTENANCE` back to `DISPONIBLE`.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Request body:** None.
- **Response body (`200 OK`):** `MachineResponseDTO` with `etat = "DISPONIBLE"`.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`ConflictException` if `etat != EN_MAINTENANCE`).
- **Business rules & side effects:** `@Transactional`; transitions `EN_MAINTENANCE -> DISPONIBLE`; writes `AuditLog` (`action="END_MAINTENANCE"`, `entityType="MACHINE"`).

#### `DELETE /api/machines/{id}`
- **Purpose:** Delete a machine by ID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`204 No Content`):** Empty.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (if referenced by existing rentals or sales).
- **Business rules & side effects:** Deletes `Machine`; writes `AuditLog` (`action="DELETE"`, `entityType="MACHINE"`).

---

### 6.4 ArticleQuincaillerieController (`/api/articles-quincaillerie`)

#### `GET /api/articles-quincaillerie`
- **Purpose:** List, filter (search, category, low-stock flag), and paginate hardware articles.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `search` | `string` | No | `null` | Case-insensitive match on `nom`, `marque`, `codeBarre`, or `categorie.nom` |
| `categorieId` | `UUID` | No | `null` | Filter by category UUID |
| `lowStock` | `boolean` | No | `null` | If `true`, returns only articles where `quantiteStock <= COALESCE(seuilReappro, 0)` |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<ArticleQuincaillerieResponseDTO>` sorted by `nom ASC`.

```json
{
  "content": [
    {
      "id": "c3d4e5f6-a7b8-4c9d-0e1f-2a3b4c5d6e7f",
      "nom": "Boite vis acier 6x40",
      "description": "Vis a bois tete fraisee",
      "marque": "Fischer",
      "modele": "6x40",
      "prixVenteHT": 14.5,
      "tauxTVA": 19.0,
      "etat": "DISPONIBLE",
      "categorieId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
      "categorieNom": "Quincaillerie",
      "quantiteStock": 4,
      "unite": "boite",
      "seuilReappro": 10,
      "codeBarre": "3000123456789"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400`, `401`.
- **Business rules & side effects:** Read-only.

#### `GET /api/articles-quincaillerie/low-stock`
- **Purpose:** List hardware articles whose stock is at or below their reorder threshold.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:** `page` (`integer`, default `0`), `size` (`integer`, default `20`, max `100`).
- **Response body (`200 OK`):** `PageResponseDTO<ArticleQuincaillerieResponseDTO>` filtered by `quantiteStock <= COALESCE(seuilReappro, 0)`, sorted by `nom ASC`.
- **Possible errors:** `401`.
- **Business rules & side effects:** Equivalent to `GET /api/articles-quincaillerie?lowStock=true`.

#### `GET /api/articles-quincaillerie/{id}`
- **Purpose:** Retrieve a single hardware article by UUID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`):** `ArticleQuincaillerieResponseDTO`.
- **Possible errors:** `400`, `401`, `404`.
- **Business rules & side effects:** Read-only.

#### `POST /api/articles-quincaillerie`
- **Purpose:** Create a new hardware article in inventory.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Request body (`ArticleQuincaillerieRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `nom` | `string` | Yes | `@NotBlank` |
| `description` | `string` | No | None |
| `marque` | `string` | No | None |
| `modele` | `string` | No | None |
| `prixVenteHT` | `number` (`Double`) | Yes | `@NotNull`, `@Positive` |
| `tauxTVA` | `number` (`Double`) | Yes | `@NotNull` |
| `categorieId` | `UUID` | Yes | `@NotNull` |
| `quantiteStock` | `integer` | Yes | `@NotNull`, `@PositiveOrZero` |
| `unite` | `string` | No | None |
| `seuilReappro` | `integer` | No | None |
| `codeBarre` | `string` | No | Unique at DB level (`409` on duplicate) |

```json
{
  "nom": "Boite vis acier 6x40",
  "description": "Vis a bois tete fraisee",
  "marque": "Fischer",
  "modele": "6x40",
  "prixVenteHT": 14.5,
  "tauxTVA": 19.0,
  "categorieId": "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d",
  "quantiteStock": 50,
  "unite": "boite",
  "seuilReappro": 10,
  "codeBarre": "3000123456789"
}
```

- **Response body (`201 Created`):** `ArticleQuincaillerieResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404` (category not found), `409` (duplicate `codeBarre`).
- **Business rules & side effects:** Automatically sets `etat = DISPONIBLE` if `quantiteStock > 0`, else `RETIRE`; writes `AuditLog` (`action="CREATE"`, `entityType="ARTICLE"`).

#### `PUT /api/articles-quincaillerie/{id}`
- **Purpose:** Update all fields (including stock quantity) of an existing hardware article.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Request body (`ArticleQuincaillerieRequestDTO`):** Same as `POST /api/articles-quincaillerie` (all `@NotNull`/`@NotBlank` fields required).
- **Response body (`200 OK`):** `ArticleQuincaillerieResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404` (article or category not found), `409` (duplicate `codeBarre`).
- **Business rules & side effects:** Recomputes `etat = quantiteStock > 0 ? DISPONIBLE : RETIRE`; writes `AuditLog` (`action="UPDATE"`, `entityType="ARTICLE"`).

#### `DELETE /api/articles-quincaillerie/{id}`
- **Purpose:** Delete a hardware article by ID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`204 No Content`):** Empty.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (if referenced by sales lines).
- **Business rules & side effects:** Deletes entity; writes `AuditLog` (`action="DELETE"`, `entityType="ARTICLE"`).

---

### 6.5 ClientController (`/api/clients`)

#### `GET /api/clients`
- **Purpose:** List, search, filter by client type, and paginate clients.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `search` | `string` | No | `null` | Case-insensitive match on `nom`, `email`, `cin`, `matriculeFiscal`, or `telephone` |
| `typeClient` | `TypeClient` | No | `null` | Filter by `PARTICULIER` or `ENTREPRISE` |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<ClientResponseDTO>` sorted by `nom ASC`.

```json
{
  "content": [
    {
      "id": "d4e5f6a7-b8c9-4d0e-1f2a-3b4c5d6e7f8a",
      "nom": "Ahmed Mansouri",
      "typeClient": "PARTICULIER",
      "matriculeFiscal": null,
      "cin": "08765432",
      "telephone": "22123456",
      "email": "ahmed.mansouri@example.tn"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400`, `401`.
- **Business rules & side effects:** Read-only.

#### `GET /api/clients/{id}`
- **Purpose:** Retrieve a single client by UUID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`):** `ClientResponseDTO`.
- **Possible errors:** `400`, `401`, `404`.
- **Business rules & side effects:** Read-only.

#### `POST /api/clients`
- **Purpose:** Register a new individual or business client.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Request body (`ClientRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `nom` | `string` | Yes | `@NotBlank` |
| `typeClient` | `TypeClient` | Yes | `@NotNull` (`PARTICULIER` or `ENTREPRISE`) |
| `matriculeFiscal` | `string` | Conditional | Required non-blank when `typeClient == ENTREPRISE` |
| `cin` | `string` | Conditional | Required non-blank when `typeClient == PARTICULIER` |
| `telephone` | `string` | No | None |
| `email` | `string` | No | `@Email`; unique at DB level (`409` on duplicate) |

```json
{
  "nom": "Societe Batiment Plus",
  "typeClient": "ENTREPRISE",
  "matriculeFiscal": "1234567/A/M/000",
  "cin": null,
  "telephone": "71123456",
  "email": "contact@batimentplus.tn"
}
```

- **Response body (`201 Created`):** `ClientResponseDTO`.
- **Possible errors:** `400` (`MethodArgumentNotValidException` or `InvalidClientDataException`), `401`, `403`, `409` (duplicate `email`).
- **Business rules & side effects:** Enforces `CIN` for `PARTICULIER` and `matriculeFiscal` for `ENTREPRISE`; writes `AuditLog` (`action="CREATE"`, `entityType="CLIENT"`).

#### `PUT /api/clients/{id}`
- **Purpose:** Update an existing client's details.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Path params:** `id` (`UUID`, required).
- **Request body (`ClientRequestDTO`):** Same as `POST /api/clients`.
- **Response body (`200 OK`):** `ClientResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (duplicate `email`).
- **Business rules & side effects:** Re-runs `PARTICULIER`/`ENTREPRISE` business validation; writes `AuditLog` (`action="UPDATE"`, `entityType="CLIENT"`).

#### `DELETE /api/clients/{id}`
- **Purpose:** Delete a client by ID.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`204 No Content`):** Empty.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (if referenced by rentals or sales).
- **Business rules & side effects:** Deletes `Client`; writes `AuditLog` (`action="DELETE"`, `entityType="CLIENT"`).

---

### 6.6 EmployeController (`/api/employes`)

#### `GET /api/employes`
- **Purpose:** List, filter by search/role, and paginate employee accounts.
- **Allowed roles:** `ADMINISTRATEUR` only.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `search` | `string` | No | `null` | Case-insensitive match on `nom`, `email`, or `cin` |
| `role` | `RoleEmploye` | No | `null` | Filter by exact role |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<EmployeResponseDTO>` sorted by `nom ASC`.

```json
{
  "content": [
    {
      "id": "e5f6a7b8-c9d0-4e1f-2a3b-4c5d6e7f8a9b",
      "nom": "Agent Lecture Seule",
      "cin": "10000005",
      "email": "agent-ro@quincaillerie.tn",
      "telephone": "20555555",
      "role": "LECTURE_SEULE"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400`, `401`, `403`.
- **Business rules & side effects:** Passwords (`motDePasse`) are never returned.

#### `GET /api/employes/{id}`
- **Purpose:** Retrieve a single employee by UUID.
- **Allowed roles:** `ADMINISTRATEUR` only.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`):** `EmployeResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404`.
- **Business rules & side effects:** Read-only; password omitted.

#### `POST /api/employes`
- **Purpose:** Create a new employee account with a BCrypt-hashed password.
- **Allowed roles:** `ADMINISTRATEUR` only.
- **Request body (`EmployeRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `nom` | `string` | Yes | `@NotBlank` |
| `cin` | `string` | Yes | `@NotBlank` |
| `email` | `string` | Yes | `@NotBlank`, `@Email` |
| `telephone` | `string` | No | None |
| `motDePasse` | `string` | Yes | `@NotBlank`, `@Size(min = 8)` |
| `role` | `string` | Yes | `@NotBlank`; parsed via `RoleEmploye.valueOf(role.trim().toUpperCase())` |

```json
{
  "nom": "Nadia Mansour",
  "cin": "12345679",
  "email": "nadia@quincaillerie.tn",
  "telephone": "20999999",
  "motDePasse": "<INITIAL_PASSWORD_MIN_8_CHARS>",
  "role": "AGENT"
}
```

- **Response body (`201 Created`):** `EmployeResponseDTO`.
- **Possible errors:** `400` (validation or invalid role string via `IllegalArgumentException`), `401`, `403`, `409` (`ConflictException` if `cin` or `email` already exists).
- **Business rules & side effects:** Hashes `motDePasse` with `BCryptPasswordEncoder`; writes `AuditLog` (`action="CREATE"`, `entityType="EMPLOYE"`).

#### `PUT /api/employes/{id}`
- **Purpose:** Update an employee's details, role, and optionally their password.
- **Allowed roles:** `ADMINISTRATEUR` only.
- **Path params:** `id` (`UUID`, required).
- **Request body (`EmployeUpdateRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `nom` | `string` | Yes | `@NotBlank` |
| `cin` | `string` | Yes | `@NotBlank` |
| `email` | `string` | Yes | `@NotBlank`, `@Email` |
| `telephone` | `string` | No | None |
| `motDePasse` | `string` | No | Optional; if provided, `@Size(min = 8)` applies; only re-hashed if non-null and non-blank |
| `role` | `string` | Yes | `@NotBlank`; parsed via `RoleEmploye.valueOf(role.trim().toUpperCase())` |

```json
{
  "nom": "Nadia Mansour",
  "cin": "12345679",
  "email": "nadia@quincaillerie.tn",
  "telephone": "20888888",
  "role": "MAGASINIER"
}
```

- **Response body (`200 OK`):** `EmployeResponseDTO`.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`ConflictException` if another employee already uses the `cin` or `email`).
- **Business rules & side effects:** Keeps existing `motDePasse` if `motDePasse` is omitted/null/blank; writes `AuditLog` (`action="UPDATE"`, `entityType="EMPLOYE"`).

#### `DELETE /api/employes/{id}`
- **Purpose:** Delete an employee account by ID.
- **Allowed roles:** `ADMINISTRATEUR` only.
- **Path params:** `id` (`UUID`, required).
- **Response body (`204 No Content`):** Empty.
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (if referenced by existing rentals or sales).
- **Business rules & side effects:** Deletes `Employe`; writes `AuditLog` (`action="DELETE"`, `entityType="EMPLOYE"`).

---

### 6.7 LocationController (`/api/locations`)

#### `GET /api/locations`
- **Purpose:** List, filter (status, overdue flag, client, machine), and paginate rentals.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `statut` | `StatutLocation` | No | `null` | Filter by `EN_COURS`, `TERMINEE`, or `ANNULEE` |
| `overdue` | `boolean` | No | `null` | `true`: `statut = EN_COURS AND dateFinPrevue < today`; `false`: `statut != EN_COURS OR dateFinPrevue >= today` |
| `clientId` | `UUID` | No | `null` | Filter by client UUID |
| `machineId` | `UUID` | No | `null` | Filter by machine UUID |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<LocationResponseDTO>` sorted by `dateDebut DESC`.

```json
{
  "content": [
    {
      "id": "f6a7b8c9-d0e1-4f2a-3b4c-5d6e7f8a9b0c",
      "dateDebut": "2026-11-26",
      "dateFinPrevue": "2026-11-29",
      "dateRetour": null,
      "statut": "EN_COURS",
      "caution": 600.0,
      "penaliteRetard": 0.0,
      "fraisTransport": 20.0,
      "montantLocationHT": 255.0,
      "montantTotalTTC": 323.45,
      "modeLivraison": "LIVRAISON",
      "clientId": "d4e5f6a7-b8c9-4d0e-1f2a-3b4c5d6e7f8a",
      "clientNom": "Ahmed Mansouri",
      "machineId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
      "machineNom": "Betonniere 350L",
      "employeId": "e5f6a7b8-c9d0-4e1f-2a3b-4c5d6e7f8a9b",
      "employeNom": "Yosra Chaabane"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400`, `401`.
- **Business rules & side effects:** Read-only.

#### `GET /api/locations/{id}`
- **Purpose:** Retrieve a single rental by UUID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`):** `LocationResponseDTO`.
- **Possible errors:** `400`, `401`, `404`.
- **Business rules & side effects:** Read-only.

#### `POST /api/locations`
- **Purpose:** Create a new machine rental (immediate or future reservation) with overlap checking and price calculation.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Request body (`LocationRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `clientId` | `UUID` | Yes | `@NotNull` |
| `machineId` | `UUID` | Yes | `@NotNull` |
| `dateDebut` | `LocalDate` (`YYYY-MM-DD`) | Yes | `@NotNull`, `@FutureOrPresent` |
| `dateFinPrevue` | `LocalDate` (`YYYY-MM-DD`) | Yes | `@NotNull`; must be strictly after `dateDebut` |
| `caution` | `number` (`Double`) | No | Defaults to `machine.caution` if `null` |
| `fraisTransport` | `number` (`Double`) | No | Defaults to `0.0` if `null` |
| `modeLivraison` | `ModeLivraison` | No | `LIVRAISON` or `RETRAIT` |

```json
{
  "clientId": "d4e5f6a7-b8c9-4d0e-1f2a-3b4c5d6e7f8a",
  "machineId": "b2c3d4e5-f6a7-4b8c-9d0e-1f2a3b4c5d6e",
  "dateDebut": "2026-11-26",
  "dateFinPrevue": "2026-11-29",
  "caution": 600.0,
  "fraisTransport": 20.0,
  "modeLivraison": "LIVRAISON"
}
```

- **Response body (`201 Created`):** `LocationResponseDTO`.
- **Possible errors:** `400` (`MethodArgumentNotValidException` or `InvalidClientDataException` if `dateFinPrevue <= dateDebut`), `401`, `403`, `404` (client, machine, or authenticated employee not found), `409` (`MachineIndisponibleException` if machine is `VENDU`/`RETIRE`/`EN_MAINTENANCE` or has an overlapping `EN_COURS` rental).
- **Business rules & side effects:** `@Transactional`. Sets `statut = EN_COURS`, `penaliteRetard = 0.0`, resolves `employe` from JWT, computes `montantLocationHT` and `montantTotalTTC`, flips `machine.etat = LOUE` if `dateDebut <= today` (future bookings keep machine's current state), writes `AuditLog` (`action="CREATE"`, `entityType="LOCATION"`).

#### `POST /api/locations/{id}/retour`
- **Purpose:** Mark an active rental as returned, calculate any late penalty, and free the machine if no other active rental covers today.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Path params:** `id` (`UUID`, required).
- **Request body:** None.
- **Response body (`200 OK`):** `LocationResponseDTO` (`statut = TERMINEE`, `dateRetour = today`).
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`ConflictException` if `statut != EN_COURS`).
- **Business rules & side effects:** `@Transactional`. Sets `dateRetour = LocalDate.now()`, `statut = TERMINEE`, computes `penaliteRetard` if overdue (`ChronoUnit.DAYS.between(dateFinPrevue, today) * app.location.penalite-jour`), updates `montantTotalTTC`, restores `machine.etat = DISPONIBLE` only if `machine.etat == LOUE` and no other `EN_COURS` rental has `dateDebut <= today`, writes `AuditLog` (`action="RETURN"`, `entityType="LOCATION"`).

#### `POST /api/locations/{id}/annuler`
- **Purpose:** Cancel an active rental (`ANNULEE`) and free the machine if no other active rental covers today.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Path params:** `id` (`UUID`, required).
- **Request body:** None.
- **Response body (`200 OK`):** `LocationResponseDTO` (`statut = ANNULEE`).
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`ConflictException` if `statut != EN_COURS`).
- **Business rules & side effects:** `@Transactional`. Sets `statut = ANNULEE`; restores `machine.etat = DISPONIBLE` if `machine.etat == LOUE` and no other `EN_COURS` rental has `dateDebut <= today`; writes `AuditLog` (`action="CANCEL"`, `entityType="LOCATION"`).

---

### 6.8 VenteController (`/api/ventes`)

#### `GET /api/ventes`
- **Purpose:** List, filter (date range, client, payment mode, sale status), and paginate sales.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `from` | `LocalDate` (`YYYY-MM-DD`) | No | `null` | Inclusive start date (`date >= from`) |
| `to` | `LocalDate` (`YYYY-MM-DD`) | No | `null` | Inclusive end date (`date <= to`; must be `>= from`) |
| `clientId` | `UUID` | No | `null` | Filter by client UUID |
| `modePaiement` | `ModePaiement` | No | `null` | Filter by `ESPECES`, `CHEQUE`, `VIREMENT`, or `CARTE` |
| `statut` | `StatutVente` | No | `null` | Filter by `VALIDEE` (also matches `null` legacy rows) or `ANNULEE` |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<VenteResponseDTO>` sorted by `date DESC`.

```json
{
  "content": [
    {
      "id": "a7b8c9d0-e1f2-4a3b-4c5d-6e7f8a9b0c1d",
      "date": "2026-11-26",
      "statut": "VALIDEE",
      "clientId": "d4e5f6a7-b8c9-4d0e-1f2a-3b4c5d6e7f8a",
      "clientNom": "Ahmed Mansouri",
      "employeId": "e5f6a7b8-c9d0-4e1f-2a3b-4c5d6e7f8a9b",
      "employeNom": "Yosra Chaabane",
      "modePaiement": "CARTE",
      "fraisTransport": 10.0,
      "lignes": [
        {
          "id": "b8c9d0e1-f2a3-4b4c-5d6e-7f8a9b0c1d2e",
          "equipementId": "c3d4e5f6-a7b8-4c9d-0e1f-2a3b4c5d6e7f",
          "equipementNom": "Boite vis acier 6x40",
          "quantite": 2,
          "prixUnitaireHT": 14.5,
          "tauxTVA": 19.0
        }
      ],
      "montantTotalHT": 29.0,
      "montantTotalTVA": 5.51,
      "montantTotalTTC": 44.51
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400` (`to < from` or invalid params), `401`.
- **Business rules & side effects:** Read-only.

#### `GET /api/ventes/{id}`
- **Purpose:** Retrieve a single sale and its line items by UUID.
- **Allowed roles:** `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`.
- **Path params:** `id` (`UUID`, required).
- **Response body (`200 OK`):** `VenteResponseDTO`.
- **Possible errors:** `400`, `401`, `404`.
- **Business rules & side effects:** Read-only.

#### `POST /api/ventes`
- **Purpose:** Record a multi-line sale, computing totals server-side and updating equipment stock/state.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Request body (`VenteRequestDTO`):**

| Field | Type | Required | Validation |
| :--- | :--- | :---: | :--- |
| `clientId` | `UUID` | Yes | `@NotNull` |
| `modePaiement` | `ModePaiement` | Yes | `@NotNull` (`ESPECES`, `CHEQUE`, `VIREMENT`, `CARTE`) |
| `fraisTransport` | `number` (`Double`) | No | Defaults to `0.0` if `null` |
| `lignes` | `array<LigneVenteRequestDTO>` | Yes | `@NotEmpty`, `@Valid` |
| `lignes[].equipementId` | `UUID` | Yes | `@NotNull` |
| `lignes[].quantite` | `integer` | Yes | `@NotNull`, `@Positive` (`>= 1`) |

```json
{
  "clientId": "d4e5f6a7-b8c9-4d0e-1f2a-3b4c5d6e7f8a",
  "modePaiement": "CARTE",
  "fraisTransport": 10.0,
  "lignes": [
    {
      "equipementId": "c3d4e5f6-a7b8-4c9d-0e1f-2a3b4c5d6e7f",
      "quantite": 2
    }
  ]
}
```

- **Response body (`201 Created`):** `VenteResponseDTO`.
- **Possible errors:** `400` (validation failed, `VenteInvalideException` if equipment `etat != DISPONIBLE`, machine `quantite != 1`, or article `quantite > quantiteStock`), `401`, `403`, `404` (client, equipment, or authenticated employee not found).
- **Business rules & side effects:** `@Transactional`. Sets `date = LocalDate.now()`, `statut = VALIDEE`, resolves `employe` from JWT, reads `prixVenteHT` & `tauxTVA` exclusively from `Equipement`, sets `Machine.etat = VENDU` or decrements `ArticleQuincaillerie.quantiteStock` (setting `RETIRE` at `0`), rounds totals to 2 decimals, writes `AuditLog` (`action="CREATE"`, `entityType="VENTE"`).

#### `POST /api/ventes/{id}/annuler`
- **Purpose:** Cancel/refund a validated sale and restore equipment stock or machine availability.
- **Allowed roles:** `ADMINISTRATEUR`, `AGENT`.
- **Path params:** `id` (`UUID`, required).
- **Request body:** None.
- **Response body (`200 OK`):** `VenteResponseDTO` (`statut = ANNULEE`).
- **Possible errors:** `400`, `401`, `403`, `404`, `409` (`ConflictException` if already `ANNULEE`).
- **Business rules & side effects:** `@Transactional`. Unwraps lazy Hibernate proxies (`Hibernate.unproxy`) for each line's `Equipement`: restores `Machine.etat` from `VENDU` to `DISPONIBLE`; increments `ArticleQuincaillerie.quantiteStock` by `ligne.quantite` and sets `etat = DISPONIBLE` (when stock > 0); sets `vente.statut = ANNULEE`; writes `AuditLog` (`action="CANCEL"`, `entityType="VENTE"`).

---

### 6.9 AuditLogController (`/api/audit-logs`)

#### `GET /api/audit-logs`
- **Purpose:** Search and paginate the audit log of mutations and logins.
- **Allowed roles:** `ADMINISTRATEUR`, `COMPTABLE`.
- **Query params:**

| Name | Type | Required | Default | Meaning |
| :--- | :--- | :---: | :---: | :--- |
| `actorEmail` | `string` | No | `null` | Case-insensitive substring match on `actorEmail` |
| `entityType` | `string` | No | `null` | Exact match (case-insensitive) e.g. `AUTH`, `CATEGORIE`, `MACHINE`, `ARTICLE`, `CLIENT`, `EMPLOYE`, `LOCATION`, `VENTE` |
| `action` | `string` | No | `null` | Exact match (case-insensitive) e.g. `LOGIN`, `CREATE`, `UPDATE`, `DELETE`, `MAINTENANCE`, `END_MAINTENANCE`, `RETURN`, `CANCEL` |
| `from` | `LocalDateTime` (ISO-8601) | No | `null` | `timestamp >= from` (e.g. `2026-11-26T00:00:00`) |
| `to` | `LocalDateTime` (ISO-8601) | No | `null` | `timestamp <= to` |
| `page` | `integer` | No | `0` | Zero-based page index |
| `size` | `integer` | No | `20` | Page size (max `100`) |

- **Response body (`200 OK`):** `PageResponseDTO<AuditLogResponseDTO>` sorted by `timestamp DESC`.

```json
{
  "content": [
    {
      "id": "c9d0e1f2-a3b4-4c5d-6e7f-8a9b0c1d2e3f",
      "timestamp": "2026-11-26T16:10:05.321",
      "actorEmail": "agent@quincaillerie.tn",
      "actorRole": "ROLE_AGENT",
      "action": "CANCEL",
      "entityType": "VENTE",
      "entityId": "a7b8c9d0-e1f2-4a3b-4c5d-6e7f8a9b0c1d",
      "details": "Annulation et remboursement vente (TTC=44.51)"
    }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1,
  "last": true
}
```

- **Possible errors:** `400` (invalid `LocalDateTime`), `401`, `403`.
- **Business rules & side effects:** Read-only.

---

## 7. Entity and DTO Reference

### Entity Relationships

```text
Categorie (1) <--- (N) Equipement [JOINED inheritance]
                         ├── Machine
                         └── ArticleQuincaillerie

Client (1) <--- (N) Location (N) ---> (1) Machine
Employe (1) <-- (N) Location

Client (1) <--- (N) Vente (1) <---> (N) LigneVente (N) ---> (1) Equipement
Employe (1) <-- (N) Vente

AuditLog (standalone table, references entityId as string)
```

- `Machine.categorieId` / `ArticleQuincaillerie.categorieId` -> `Categorie.id`
- `Location.clientId` -> `Client.id`; `Location.machineId` -> `Machine.id`; `Location.employeId` -> `Employe.id` (derived server-side from JWT)
- `Vente.clientId` -> `Client.id`; `Vente.employeId` -> `Employe.id` (derived server-side from JWT)
- `LigneVente.vente` -> `Vente.id`; `LigneVente.equipementId` -> `Equipement.id` (either `Machine` or `ArticleQuincaillerie`)

### Complete DTO Field Tables

> **Important:** Fields marked **[SERVER-COMPUTED / DO NOT SEND]** are generated or enforced by the backend and do not exist on Request DTOs. Never invent or pass client-side prices, totals, statuses, or employee IDs on write requests.

#### Auth DTOs
- **`LoginRequestDTO`:** `email` (`String`, `@NotBlank`), `motDePasse` (`String`, `@NotBlank`).
- **`LoginResponseDTO`:** `token` (`String`), `nom` (`String`), `role` (`RoleEmploye`).

#### Category DTOs
- **`CategorieRequestDTO`:** `nom` (`String`, `@NotBlank`), `description` (`String`).
- **`CategorieResponseDTO`:** `id` (`UUID`, **[SERVER-COMPUTED]**), `nom` (`String`), `description` (`String`).

#### Machine DTOs
- **`MachineRequestDTO`:** `nom` (`String`, `@NotBlank`), `description` (`String`), `marque` (`String`), `modele` (`String`), `prixVenteHT` (`Double`, `@NotNull`, `@Positive`), `tauxTVA` (`Double`, `@NotNull`), `categorieId` (`UUID`, `@NotNull`), `numeroSerie` (`String`, unique), `prixLocationJourHT` (`Double`, `@Positive`, DB `NOT NULL`), `dateAcquisition` (`LocalDate`), `intervalleMaintenanceJours` (`Integer`), `caution` (`Double`).
- **`MachineResponseDTO`:** All `MachineRequestDTO` fields + `id` (`UUID`, **[SERVER-COMPUTED]**), `etat` (`EtatEquipement`, **[SERVER-COMPUTED]** on create / transitions), `categorieNom` (`String`, **[SERVER-COMPUTED]**).
- **`MachineDisponibiliteDTO`:** `machineId` (`UUID`), `machineNom` (`String`), `etatActuel` (`EtatEquipement`), `dateDebut` (`LocalDate`), `dateFin` (`LocalDate`), `disponible` (`boolean`), `raison` (`String`).

#### Hardware Article DTOs
- **`ArticleQuincaillerieRequestDTO`:** `nom` (`String`, `@NotBlank`), `description` (`String`), `marque` (`String`), `modele` (`String`), `prixVenteHT` (`Double`, `@NotNull`, `@Positive`), `tauxTVA` (`Double`, `@NotNull`), `categorieId` (`UUID`, `@NotNull`), `quantiteStock` (`Integer`, `@NotNull`, `@PositiveOrZero`), `unite` (`String`), `seuilReappro` (`Integer`), `codeBarre` (`String`, unique).
- **`ArticleQuincaillerieResponseDTO`:** All `ArticleQuincaillerieRequestDTO` fields + `id` (`UUID`, **[SERVER-COMPUTED]**), `etat` (`EtatEquipement`, **[SERVER-COMPUTED]** from `quantiteStock > 0`), `categorieNom` (`String`, **[SERVER-COMPUTED]**).

#### Client DTOs
- **`ClientRequestDTO`:** `nom` (`String`, `@NotBlank`), `typeClient` (`TypeClient`, `@NotNull`), `matriculeFiscal` (`String`, required if `ENTREPRISE`), `cin` (`String`, required if `PARTICULIER`), `telephone` (`String`), `email` (`String`, `@Email`, unique).
- **`ClientResponseDTO`:** `id` (`UUID`, **[SERVER-COMPUTED]**) + all `ClientRequestDTO` fields.

#### Employee DTOs
- **`EmployeRequestDTO`:** `nom` (`String`, `@NotBlank`), `cin` (`String`, `@NotBlank`), `email` (`String`, `@NotBlank`, `@Email`), `telephone` (`String`), `motDePasse` (`String`, `@NotBlank`, `@Size(min = 8)`), `role` (`String`, `@NotBlank`).
- **`EmployeUpdateRequestDTO`:** `nom` (`String`, `@NotBlank`), `cin` (`String`, `@NotBlank`), `email` (`String`, `@NotBlank`, `@Email`), `telephone` (`String`), `motDePasse` (`String`, optional, `@Size(min = 8)` if provided), `role` (`String`, `@NotBlank`).
- **`EmployeResponseDTO`:** `id` (`UUID`, **[SERVER-COMPUTED]**), `nom` (`String`), `cin` (`String`), `email` (`String`), `telephone` (`String`), `role` (`RoleEmploye`). (`motDePasse` is never returned.)

#### Rental DTOs
- **`LocationRequestDTO`:** `clientId` (`UUID`, `@NotNull`), `machineId` (`UUID`, `@NotNull`), `dateDebut` (`LocalDate`, `@NotNull`, `@FutureOrPresent`), `dateFinPrevue` (`LocalDate`, `@NotNull`), `caution` (`Double`, optional — defaults to `machine.caution`), `fraisTransport` (`Double`, optional — defaults to `0.0`), `modeLivraison` (`ModeLivraison`, optional).
- **`LocationResponseDTO`:**
  - Request/copied: `dateDebut`, `dateFinPrevue`, `caution`, `fraisTransport`, `modeLivraison`, `clientId`, `machineId`.
  - **[SERVER-COMPUTED / DO NOT SEND]:** `id` (`UUID`), `dateRetour` (`LocalDate`), `statut` (`StatutLocation`), `penaliteRetard` (`Double`), `montantLocationHT` (`Double`), `montantTotalTTC` (`Double`), `clientNom` (`String`), `machineNom` (`String`), `employeId` (`UUID`), `employeNom` (`String`).

#### Sale DTOs
- **`VenteRequestDTO`:** `clientId` (`UUID`, `@NotNull`), `modePaiement` (`ModePaiement`, `@NotNull`), `fraisTransport` (`Double`, optional — defaults to `0.0`), `lignes` (`List<LigneVenteRequestDTO>`, `@NotEmpty`, `@Valid`).
- **`LigneVenteRequestDTO`:** `equipementId` (`UUID`, `@NotNull`), `quantite` (`Integer`, `@NotNull`, `@Positive`).
- **`VenteResponseDTO`:**
  - Request/copied: `clientId`, `modePaiement`, `fraisTransport`.
  - **[SERVER-COMPUTED / DO NOT SEND]:** `id` (`UUID`), `date` (`LocalDate`), `statut` (`StatutVente`), `clientNom` (`String`), `employeId` (`UUID`), `employeNom` (`String`), `lignes` (`List<LigneVenteResponseDTO>`), `montantTotalHT` (`Double`), `montantTotalTVA` (`Double`), `montantTotalTTC` (`Double`).
- **`LigneVenteResponseDTO`:** `id` (`UUID`, **[SERVER-COMPUTED]**), `equipementId` (`UUID`), `equipementNom` (`String`, **[SERVER-COMPUTED]**), `quantite` (`Integer`), `prixUnitaireHT` (`Double`, **[SERVER-COMPUTED]** from `Equipement.prixVenteHT`), `tauxTVA` (`Double`, **[SERVER-COMPUTED]** from `Equipement.tauxTVA`).

#### Infrastructure DTOs
- **`AuditLogResponseDTO`:** `id` (`UUID`), `timestamp` (`LocalDateTime`), `actorEmail` (`String`), `actorRole` (`String`), `action` (`String`), `entityType` (`String`), `entityId` (`String`), `details` (`String`).
- **`PageResponseDTO<T>`:** `content` (`List<T>`), `page` (`int`), `size` (`int`), `totalElements` (`long`), `totalPages` (`int`), `last` (`boolean`).
- **`ErrorResponseDTO`:** `timestamp` (`LocalDateTime`), `status` (`int`), `error` (`String`), `message` (`String`), `details` (`List<String>`).

---

## 8. Business Rules and State Machines

### 8.1 Machine State Machine (`EtatEquipement`)

```text
  [POST /api/machines] ──> DISPONIBLE
                             │   ▲
   POST /machines/{id}/      │   │  POST /machines/{id}/fin-maintenance
   maintenance               ▼   │
                         EN_MAINTENANCE

   DISPONIBLE ──(POST /locations, dateDebut <= today)──> LOUE
   LOUE ───────(POST /locations/{id}/retour or /annuler, no other active rental covering today)──> DISPONIBLE

   DISPONIBLE ──(POST /ventes containing this machine)──> VENDU
   VENDU ───────(POST /ventes/{id}/annuler)─────────────> DISPONIBLE
```

- `RETIRE` and `AFFECTE` exist in `EtatEquipement`: a `RETIRE` machine cannot be rented or sold; `AFFECTE` has no transition endpoint in the API (see Section 13).

### 8.2 Rental Lifecycle, Overlap & Formulas

- **States (`StatutLocation`):** `EN_COURS` -> `TERMINEE` (via `/retour`) or `EN_COURS` -> `ANNULEE` (via `/annuler`). Terminal states (`TERMINEE`, `ANNULEE`) cannot transition further (`409 Conflict`).
- **Date validation:** `dateDebut` must be `@FutureOrPresent`; `dateFinPrevue` must be strictly after `dateDebut` (`400 Bad Request`).
- **Overlap rule (`LocationRepository.existsOverlappingActiveRental`):**
  - Blocked immediately if `machine.etat` is `VENDU`, `RETIRE`, or `EN_MAINTENANCE` (`409`).
  - Blocked if any `Location` for the machine has `statut = EN_COURS` AND `dateDebut <= reqDateFin` AND (`dateFinPrevue >= reqDateDebut` OR `today >= reqDateDebut`).
  - Effect: future non-overlapping reservations succeed even if the machine is currently `LOUE` today, while unreturned overdue rentals (`dateFinPrevue < today` still `EN_COURS`) block bookings starting `today` or earlier.
- **Rental amount formulas (`LocationService`):**
  - `jours = Math.max(1, ChronoUnit.DAYS.between(dateDebut, dateFinPrevue))`
  - `montantLocationHT = round2(jours * prixLocationJourHT)`
  - `montantTVA = round2(montantLocationHT * (tauxTVA / 100.0))`
  - `montantTotalTTC (at creation) = round2(montantLocationHT + montantTVA + fraisTransport)`
- **Late penalty formula (on `/retour`):**
  - Config property: `app.location.penalite-jour=${LOCATION_PENALITE_JOUR:20.0}` (default `20.0` per day).
  - If `today > dateFinPrevue`: `joursRetard = ChronoUnit.DAYS.between(dateFinPrevue, today)`, `penaliteRetard = round2(joursRetard * penaliteParJour)`; else `0.0`.
  - Updated `montantTotalTTC = round2(montantLocationHT * (1 + tauxTVA / 100.0) + fraisTransport + penaliteRetard)`.

### 8.3 Sale Lifecycle, Stock Rules & Formulas

- **States (`StatutVente`):** `VALIDEE` (on create) -> `ANNULEE` (via `POST /api/ventes/{id}/annuler`). Cancelling an already `ANNULEE` sale returns `409 Conflict`.
- **Availability & quantity rules:**
  - Every `Equipement` in `lignes` must have `etat == DISPONIBLE` (`400 VenteInvalideException` otherwise).
  - If `Equipement` is a `Machine`: `quantite` must be `1` (`400` otherwise); machine transitions to `VENDU`.
  - If `Equipement` is an `ArticleQuincaillerie`: `quantiteStock - quantite` must be `>= 0` (`400` otherwise); stock is decremented and `etat` becomes `RETIRE` if `0`, else `DISPONIBLE`.
- **Pricing & totals (`VenteService`):**
  - Unit price (`prixVenteHT`) and tax rate (`tauxTVA`) are always read from the `Equipement` entity.
  - `totalHT = sum(line.quantite * line.prixUnitaireHT)`
  - `totalTVA = sum(line.quantite * line.prixUnitaireHT * (line.tauxTVA / 100.0))`
  - `montantTotalHT = round2(totalHT)`, `montantTotalTVA = round2(totalTVA)`, `montantTotalTTC = round2(totalHT + totalTVA + fraisTransport)`.
  - `round2(x) = Math.round(x * 100) / 100.0`.
- **Sale cancellation (`/annuler`):** Unwraps lazy Hibernate proxies (`Hibernate.unproxy`), sets `Machine` (`VENDU` -> `DISPONIBLE`), restores `ArticleQuincaillerie` `quantiteStock += line.quantite` and `etat = DISPONIBLE`, and marks `vente.statut = ANNULEE`.

### 8.4 Article, Client & Employee Rules

- **Articles:** On `create` and `update`, `etat = quantiteStock > 0 ? DISPONIBLE : RETIRE`. Low stock is defined as `quantiteStock <= COALESCE(seuilReappro, 0)`. `codeBarre` is unique at DB level (`409`).
- **Clients:** `ENTREPRISE` requires non-blank `matriculeFiscal`; `PARTICULIER` requires non-blank `cin` (`400 InvalidClientDataException`). `email` is unique at DB level (`409`).
- **Employees:** On `create`, `cin` and `email` must not already exist (`409 ConflictException`). On `update`, `cin` and `email` must not match another employee (`409 ConflictException`). Password must be `>= 8` chars on create (and if supplied on update) and is stored BCrypt-hashed.

---

## 9. Proposed MCP Tools

### 9.1 READ Tools

#### 1. `search_machines`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/machines`
- **Description:** Search and filter machinery by state, keyword (name, brand, model, serial, category), category ID, or date availability window. Use this to browse machines or find machines available to rent; use `get_machine` if you already have a machine UUID.
- **Input schema:**
```json
{
  "type": "object",
  "properties": {
    "etat": { "type": "string", "enum": ["DISPONIBLE", "LOUE", "VENDU", "EN_MAINTENANCE", "AFFECTE", "RETIRE"], "description": "Optional machine state filter" },
    "search": { "type": "string", "description": "Case-insensitive search across name, brand, model, serial number, or category" },
    "categorieId": { "type": "string", "format": "uuid", "description": "Optional category UUID" },
    "availableFrom": { "type": "string", "format": "date", "description": "Start date (YYYY-MM-DD); must be paired with availableTo" },
    "availableTo": { "type": "string", "format": "date", "description": "End date (YYYY-MM-DD); must be >= availableFrom" },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ totalElements, totalPages, page, items: [{ id, nom, marque, modele, numeroSerie, etat, categorieNom, prixLocationJourHT, prixVenteHT, caution }] }`.

#### 2. `check_machine_availability`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/machines/{id}/disponibilite?dateDebut=...&dateFin=...`
- **Description:** Check whether one specific machine is free for rental on a date range (including single-day checks like `dateDebut == dateFin`). Use before `create_rental` or when answering "is machine X free on date Y?".
- **Input schema:**
```json
{
  "type": "object",
  "required": ["machineId", "dateDebut", "dateFin"],
  "properties": {
    "machineId": { "type": "string", "format": "uuid", "description": "Machine UUID" },
    "dateDebut": { "type": "string", "format": "date", "description": "Start date YYYY-MM-DD" },
    "dateFin": { "type": "string", "format": "date", "description": "End date YYYY-MM-DD (>= dateDebut)" }
  }
}
```
- **Compact output:** `{ machineId, machineNom, etatActuel, dateDebut, dateFin, disponible, raison }`.

#### 3. `find_free_machines_for_dates` *(Multi-step helper tool)*
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST calls chained:**
  1. Optional: `GET /api/categories?search=<categoryName>` (if user filters by category name instead of UUID).
  2. `GET /api/machines?availableFrom=<dateDebut>&availableTo=<dateFin>&categorieId=<id>&search=<keyword>&page=<page>&size=<size>`.
- **Description:** Find all machines free for a requested rental date range, optionally matching a category name or keyword. Prefer this over listing all machines and checking each one individually.
- **Input schema:**
```json
{
  "type": "object",
  "required": ["dateDebut", "dateFin"],
  "properties": {
    "dateDebut": { "type": "string", "format": "date", "description": "Start date YYYY-MM-DD" },
    "dateFin": { "type": "string", "format": "date", "description": "End date YYYY-MM-DD (>= dateDebut)" },
    "categoryQuery": { "type": "string", "description": "Optional category name substring to resolve categorieId" },
    "search": { "type": "string", "description": "Optional machine keyword" },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ dateDebut, dateFin, totalElements, machines: [{ id, nom, categorieNom, prixLocationJourHT, tauxTVA, caution, etat }] }`.

#### 4. `get_machine`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/machines/{id}`
- **Description:** Fetch full details for a single machine by UUID. Do not use to search by name (use `search_machines`).
- **Input schema:** `{ "type": "object", "required": ["id"], "properties": { "id": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** Full `MachineResponseDTO`.

#### 5. `search_articles`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/articles-quincaillerie`
- **Description:** Search hardware items by name, brand, barcode, or category, with optional low-stock filtering. Use `list_low_stock_articles` when only low-stock items are needed.
- **Input schema:**
```json
{
  "type": "object",
  "properties": {
    "search": { "type": "string", "description": "Search name, brand, barcode, or category" },
    "categorieId": { "type": "string", "format": "uuid" },
    "lowStock": { "type": "boolean" },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ totalElements, page, items: [{ id, nom, codeBarre, quantiteStock, unite, seuilReappro, etat, prixVenteHT, tauxTVA, categorieNom }] }`.

#### 6. `list_low_stock_articles`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/articles-quincaillerie/low-stock`
- **Description:** List hardware articles whose `quantiteStock <= COALESCE(seuilReappro, 0)`. Use for replenishment checks instead of pulling the full catalog.
- **Input schema:** `{ "type": "object", "properties": { "page": { "type": "integer", "minimum": 0, "default": 0 }, "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 } } }`.
- **Compact output:** `{ totalElements, page, items: [{ id, nom, quantiteStock, seuilReappro, unite, etat, categorieNom }] }`.

#### 7. `search_clients`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/clients`
- **Description:** Search clients by name, email, CIN, tax ID (`matriculeFiscal`), or phone, optionally filtered by `typeClient`. Use before creating a rental or sale to resolve `clientId`.
- **Input schema:**
```json
{
  "type": "object",
  "properties": {
    "search": { "type": "string" },
    "typeClient": { "type": "string", "enum": ["PARTICULIER", "ENTREPRISE"] },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ totalElements, page, items: [{ id, nom, typeClient, cin, matriculeFiscal, telephone, email }] }`.

#### 8. `get_client`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/clients/{id}`
- **Description:** Fetch one client record by UUID.
- **Input schema:** `{ "type": "object", "required": ["id"], "properties": { "id": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `ClientResponseDTO`.

#### 9. `list_rentals`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/locations`
- **Description:** List machine rentals filtered by status, overdue flag, client UUID, or machine UUID. Use `list_overdue_rentals` specifically for overdue active rentals.
- **Input schema:**
```json
{
  "type": "object",
  "properties": {
    "statut": { "type": "string", "enum": ["EN_COURS", "TERMINEE", "ANNULEE"] },
    "overdue": { "type": "boolean" },
    "clientId": { "type": "string", "format": "uuid" },
    "machineId": { "type": "string", "format": "uuid" },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ totalElements, page, items: [{ id, clientNom, machineNom, dateDebut, dateFinPrevue, dateRetour, statut, penaliteRetard, montantTotalTTC }] }`.

#### 10. `list_overdue_rentals`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/locations?statut=EN_COURS&overdue=true`
- **Description:** List all active (`EN_COURS`) rentals whose `dateFinPrevue` is before today.
- **Input schema:** `{ "type": "object", "properties": { "page": { "type": "integer", "minimum": 0, "default": 0 }, "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 } } }`.
- **Compact output:** `{ totalElements, page, items: [{ id, clientId, clientNom, machineId, machineNom, dateDebut, dateFinPrevue, caution }] }`.

#### 11. `get_rental`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/locations/{id}`
- **Description:** Get full details of a single rental by UUID.
- **Input schema:** `{ "type": "object", "required": ["id"], "properties": { "id": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `LocationResponseDTO`.

#### 12. `list_sales`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/ventes`
- **Description:** List sales filtered by date range (`from`/`to`), client UUID, payment mode, or status (`VALIDEE`/`ANNULEE`).
- **Input schema:**
```json
{
  "type": "object",
  "properties": {
    "from": { "type": "string", "format": "date" },
    "to": { "type": "string", "format": "date" },
    "clientId": { "type": "string", "format": "uuid" },
    "modePaiement": { "type": "string", "enum": ["ESPECES", "CHEQUE", "VIREMENT", "CARTE"] },
    "statut": { "type": "string", "enum": ["VALIDEE", "ANNULEE"] },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ totalElements, page, items: [{ id, date, statut, clientNom, modePaiement, montantTotalHT, montantTotalTVA, montantTotalTTC, lineCount }] }`.

#### 13. `get_sale`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/ventes/{id}`
- **Description:** Get full details and line items of a single sale by UUID.
- **Input schema:** `{ "type": "object", "required": ["id"], "properties": { "id": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `VenteResponseDTO`.

#### 14. `list_audit_logs`
- **Classification:** `READ`
- **Minimum role:** `COMPTABLE` or `ADMINISTRATEUR` (`LECTURE_SEULE` receives `403`).
- **REST call:** `GET /api/audit-logs`
- **Description:** Query the system audit trail by actor email, entity type, action, or timestamp range. Only call when authenticated as `ADMINISTRATEUR` or `COMPTABLE`.
- **Input schema:**
```json
{
  "type": "object",
  "properties": {
    "actorEmail": { "type": "string" },
    "entityType": { "type": "string", "description": "e.g. AUTH, CATEGORIE, MACHINE, ARTICLE, CLIENT, EMPLOYE, LOCATION, VENTE" },
    "action": { "type": "string", "description": "e.g. LOGIN, CREATE, UPDATE, DELETE, MAINTENANCE, END_MAINTENANCE, RETURN, CANCEL" },
    "from": { "type": "string", "format": "date-time" },
    "to": { "type": "string", "format": "date-time" },
    "page": { "type": "integer", "minimum": 0, "default": 0 },
    "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 }
  }
}
```
- **Compact output:** `{ totalElements, page, items: [{ timestamp, actorEmail, actorRole, action, entityType, entityId, details }] }`.

#### 15. `list_categories`
- **Classification:** `READ`
- **Minimum role:** `LECTURE_SEULE`
- **REST call:** `GET /api/categories`
- **Description:** List or search equipment categories. Use to resolve `categorieId` before creating machines/articles or filtering inventory.
- **Input schema:** `{ "type": "object", "properties": { "search": { "type": "string" }, "page": { "type": "integer", "minimum": 0, "default": 0 }, "size": { "type": "integer", "minimum": 1, "maximum": 100, "default": 20 } } }`.
- **Compact output:** `{ totalElements, page, items: [{ id, nom, description }] }`.

---

### 9.2 WRITE Tools

#### 16. `create_client`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `AGENT` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/clients`
- **Description:** Register a new client. Requires `cin` for `PARTICULIER` or `matriculeFiscal` for `ENTREPRISE`. Check `search_clients` first to avoid duplicates.
- **Input schema:**
```json
{
  "type": "object",
  "required": ["nom", "typeClient"],
  "properties": {
    "nom": { "type": "string" },
    "typeClient": { "type": "string", "enum": ["PARTICULIER", "ENTREPRISE"] },
    "cin": { "type": "string", "description": "Required when typeClient=PARTICULIER" },
    "matriculeFiscal": { "type": "string", "description": "Required when typeClient=ENTREPRISE" },
    "telephone": { "type": "string" },
    "email": { "type": "string", "format": "email" }
  }
}
```
- **Compact output:** `{ id, nom, typeClient, cin, matriculeFiscal, email }`.

#### 17. `create_rental`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `AGENT` (or `ADMINISTRATEUR`)
- **REST calls:** Optional pre-check `GET /api/machines/{id}/disponibilite`, then `POST /api/locations`.
- **Description:** Create a machine rental (`dateDebut >= today`, `dateFinPrevue > dateDebut`). Never supply prices or totals; the backend calculates `montantLocationHT` and `montantTotalTTC`. Confirm client, machine, dates, and estimated total with the user first.
- **Input schema:**
```json
{
  "type": "object",
  "required": ["clientId", "machineId", "dateDebut", "dateFinPrevue"],
  "properties": {
    "clientId": { "type": "string", "format": "uuid" },
    "machineId": { "type": "string", "format": "uuid" },
    "dateDebut": { "type": "string", "format": "date" },
    "dateFinPrevue": { "type": "string", "format": "date" },
    "caution": { "type": "number", "description": "Optional override; defaults to machine caution" },
    "fraisTransport": { "type": "number", "default": 0 },
    "modeLivraison": { "type": "string", "enum": ["LIVRAISON", "RETRAIT"] }
  }
}
```
- **Compact output:** `{ id, statut, clientNom, machineNom, dateDebut, dateFinPrevue, montantLocationHT, montantTotalTTC, caution }`.

#### 18. `return_rental`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `AGENT` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/locations/{id}/retour`
- **Description:** Close an `EN_COURS` rental as returned today, calculating any late penalty and freeing the machine if no other active rental covers today.
- **Input schema:** `{ "type": "object", "required": ["rentalId"], "properties": { "rentalId": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `{ id, statut, dateRetour, penaliteRetard, montantTotalTTC, machineNom }`.

#### 19. `cancel_rental`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `AGENT` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/locations/{id}/annuler`
- **Description:** Cancel an `EN_COURS` rental (`ANNULEE`) and release the machine if no other active rental covers today.
- **Input schema:** `{ "type": "object", "required": ["rentalId"], "properties": { "rentalId": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `{ id, statut, machineNom, clientNom }`.

#### 20. `create_sale`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `AGENT` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/ventes`
- **Description:** Record a multi-line sale for a client. Decrements hardware stock and marks sold machines as `VENDU`. Never send unit prices or VAT; the backend reads them from each `Equipement`. Confirm items, quantities, payment mode, and expected total with the user first.
- **Input schema:**
```json
{
  "type": "object",
  "required": ["clientId", "modePaiement", "lignes"],
  "properties": {
    "clientId": { "type": "string", "format": "uuid" },
    "modePaiement": { "type": "string", "enum": ["ESPECES", "CHEQUE", "VIREMENT", "CARTE"] },
    "fraisTransport": { "type": "number", "default": 0 },
    "lignes": {
      "type": "array",
      "minItems": 1,
      "items": {
        "type": "object",
        "required": ["equipementId", "quantite"],
        "properties": {
          "equipementId": { "type": "string", "format": "uuid" },
          "quantite": { "type": "integer", "minimum": 1 }
        }
      }
    }
  }
}
```
- **Compact output:** `{ id, date, statut, clientNom, modePaiement, montantTotalHT, montantTotalTVA, montantTotalTTC }`.

#### 21. `cancel_sale`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `AGENT` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/ventes/{id}/annuler`
- **Description:** Cancel/refund a `VALIDEE` sale (`ANNULEE`), restoring hardware stock and returning sold machines to `DISPONIBLE`.
- **Input schema:** `{ "type": "object", "required": ["saleId"], "properties": { "saleId": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `{ id, statut, clientNom, montantTotalTTC }`.

#### 22. `start_machine_maintenance`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `MAGASINIER` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/machines/{id}/maintenance`
- **Description:** Move a `DISPONIBLE` machine into `EN_MAINTENANCE` (blocks new rentals and sales). Fails with `409` if the machine is currently `LOUE` or not `DISPONIBLE`.
- **Input schema:** `{ "type": "object", "required": ["machineId"], "properties": { "machineId": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `{ id, nom, etat }`.

#### 23. `end_machine_maintenance`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `MAGASINIER` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/machines/{id}/fin-maintenance`
- **Description:** Return a machine from `EN_MAINTENANCE` back to `DISPONIBLE`.
- **Input schema:** `{ "type": "object", "required": ["machineId"], "properties": { "machineId": { "type": "string", "format": "uuid" } } }`.
- **Compact output:** `{ id, nom, etat }`.

#### 24. `create_article`
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `MAGASINIER` (or `ADMINISTRATEUR`)
- **REST call:** `POST /api/articles-quincaillerie`
- **Description:** Create a new hardware article under an existing category. Use `list_categories` first to get `categorieId`.
- **Input schema:**
```json
{
  "type": "object",
  "required": ["nom", "prixVenteHT", "tauxTVA", "categorieId", "quantiteStock"],
  "properties": {
    "nom": { "type": "string" },
    "description": { "type": "string" },
    "marque": { "type": "string" },
    "modele": { "type": "string" },
    "prixVenteHT": { "type": "number", "exclusiveMinimum": 0 },
    "tauxTVA": { "type": "number" },
    "categorieId": { "type": "string", "format": "uuid" },
    "quantiteStock": { "type": "integer", "minimum": 0 },
    "unite": { "type": "string" },
    "seuilReappro": { "type": "integer" },
    "codeBarre": { "type": "string" }
  }
}
```
- **Compact output:** `{ id, nom, quantiteStock, etat, prixVenteHT, categorieNom }`.

#### 25. `update_article_stock` *(Gap — Composite Read-Then-Full-PUT)*
- **API Gap:** There is **no** `PATCH /api/articles-quincaillerie/{id}/stock` endpoint in the backend. Updating stock requires `PUT /api/articles-quincaillerie/{id}` with the full `ArticleQuincaillerieRequestDTO`.
- **Classification:** `WRITE` — **Requires human confirmation before execution: yes**
- **Minimum role:** `MAGASINIER` (or `ADMINISTRATEUR`)
- **REST calls chained:**
  1. `GET /api/articles-quincaillerie/{id}` to fetch existing `nom`, `description`, `marque`, `modele`, `prixVenteHT`, `tauxTVA`, `categorieId`, `unite`, `seuilReappro`, `codeBarre`.
  2. `PUT /api/articles-quincaillerie/{id}` with all existing fields plus the new `quantiteStock`.
- **Note:** Because there is no optimistic lock (`@Version`) on `ArticleQuincaillerie`, concurrent edits between the `GET` and `PUT` are possible (see Section 13).

---

## 10. Safety Guidelines for the Agent

1. **Destructive & Financial Actions Require Human Confirmation:**
   - Always ask for explicit user confirmation before executing **any** `WRITE` tool, especially financial transactions (`create_sale`, `cancel_sale`, `create_rental`, `return_rental`, `cancel_rental`), state changes (`start_machine_maintenance`, `end_machine_maintenance`), or deletions (`DELETE` endpoints).
   - Before confirming `create_rental` or `create_sale`, calculate or preview the items, dates, payment/delivery mode, and expected cost so the human confirms concrete values.
2. **Never Send Server-Computed Fields:**
   - Never include `prixUnitaireHT`, `tauxTVA`, `montantTotalHT`, `montantTotalTVA`, `montantTotalTTC`, `montantLocationHT`, `penaliteRetard`, `statut`, `etat`, `dateRetour`, or `employeId` on creation requests. The backend computes totals from stored catalog entities and resolves `employe` from the JWT.
3. **Handling `400` and `409` Errors:**
   - Do **not** blindly retry `400` (validation/business error, e.g., insufficient stock, missing `CIN` vs `matriculeFiscal`, `dateFinPrevue <= dateDebut`) or `409` (conflict, e.g., machine unavailable, date overlap, duplicate `codeBarre`/`numeroSerie`, invalid state transition).
   - Read `message` and `details` from `ErrorResponseDTO` and explain the exact reason and corrective options to the user.
   - Only retry automatically on `401` (once, after re-authenticating via `/api/auth/login`).
4. **Preventing Over-Fetching:**
   - Always pass targeted filter parameters (`search`, `etat`, `lowStock=true`, `overdue=true`, `availableFrom`/`availableTo`, `from`/`to`) and keep `size` small (e.g. `10`–`20`, never > `100`). Never iterate all pages blindly into LLM context; summarize `totalElements` and paginate only when needed.

---

## 11. Example Calls (`curl`)

Replace `<BASE_URL>` (e.g. `http://localhost:8080`) and `<TOKEN>` with actual values.

```bash
# 1. AuthController - Login
curl -s -X POST "<BASE_URL>/api/auth/login" \
  -H "Content-Type: application/json" \
  -d '{"email":"agent@quincaillerie.tn","motDePasse":"<PASSWORD>"}'

# 2. CategorieController - Create category (ADMINISTRATEUR / MAGASINIER)
curl -s -X POST "<BASE_URL>/api/categories" \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"nom":"Engins de chantier","description":"Betonnieres et compacteurs"}'

# 3. MachineController - Check availability by date range
curl -s "<BASE_URL>/api/machines/<MACHINE_UUID>/disponibilite?dateDebut=2026-12-01&dateFin=2026-12-03" \
  -H "Authorization: Bearer <TOKEN>"

# 4. ArticleQuincaillerieController - List low-stock articles
curl -s "<BASE_URL>/api/articles-quincaillerie/low-stock?page=0&size=20" \
  -H "Authorization: Bearer <TOKEN>"

# 5. ClientController - Create client (ADMINISTRATEUR / AGENT)
curl -s -X POST "<BASE_URL>/api/clients" \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"nom":"Ahmed Mansouri","typeClient":"PARTICULIER","cin":"08765432","telephone":"22123456","email":"ahmed@example.tn"}'

# 6. EmployeController - Update employee (ADMINISTRATEUR only)
curl -s -X PUT "<BASE_URL>/api/employes/<EMPLOYE_UUID>" \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"nom":"Nadia Mansour","cin":"12345679","email":"nadia@quincaillerie.tn","telephone":"20888888","role":"MAGASINIER"}'

# 7. LocationController - Create rental (ADMINISTRATEUR / AGENT)
curl -s -X POST "<BASE_URL>/api/locations" \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"clientId":"<CLIENT_UUID>","machineId":"<MACHINE_UUID>","dateDebut":"2026-12-01","dateFinPrevue":"2026-12-04","fraisTransport":20.0,"modeLivraison":"LIVRAISON"}'

# 8. VenteController - Create sale (ADMINISTRATEUR / AGENT)
curl -s -X POST "<BASE_URL>/api/ventes" \
  -H "Authorization: Bearer <TOKEN>" \
  -H "Content-Type: application/json" \
  -d '{"clientId":"<CLIENT_UUID>","modePaiement":"CARTE","fraisTransport":10.0,"lignes":[{"equipementId":"<ARTICLE_UUID>","quantite":2}]}'

# 9. AuditLogController - Query audit trail (ADMINISTRATEUR / COMPTABLE)
curl -s "<BASE_URL>/api/audit-logs?entityType=VENTE&page=0&size=20" \
  -H "Authorization: Bearer <TOKEN>"
```

---

## 12. End-to-End Test Plan for MCP Builder

1. **Login failure:** Call `POST /api/auth/login` with wrong password -> expect `401` (`"Email ou mot de passe incorrect"`).
2. **Unauthenticated call:** Call `GET /api/machines` without `Authorization` header -> expect `401` (`RestAuthenticationEntryPoint`).
3. **Token refresh on 401:** Simulate an expired/corrupted cached JWT in MCP server -> verify it catches `401`, re-logs in once, and succeeds on retry.
4. **Read-only account enforcement:** Authenticate as `LECTURE_SEULE` (`agent-ro@quincaillerie.tn`) -> `GET /api/machines` returns `200`; `POST /api/clients`, `POST /api/categories`, `GET /api/employes`, and `GET /api/audit-logs` all return `403`.
5. **Cross-role isolation:** Authenticate as `AGENT` -> `POST /api/machines` returns `403`; authenticate as `MAGASINIER` -> `POST /api/locations` returns `403`.
6. **Pagination bounds:** Call `GET /api/machines?page=0&size=1` and `size=500` -> verify `size=1` returns 1 item and `size=500` clamps to `size=100`.
7. **Low-stock filter:** Create one article with `quantiteStock <= seuilReappro` and one above -> `GET /api/articles-quincaillerie/low-stock` returns only the low-stock one.
8. **Client validation rules:** Create `ENTREPRISE` without `matriculeFiscal` -> `400`; create `PARTICULIER` without `cin` -> `400`; valid payloads succeed with `201`.
9. **Client search:** `GET /api/clients?search=ahmed` matches regardless of casing across name/email/CIN/MF/phone.
10. **Machine maintenance workflow:** `POST /api/machines/{id}/maintenance` sets `EN_MAINTENANCE`; attempting to rent it returns `409`; `POST /api/machines/{id}/fin-maintenance` restores `DISPONIBLE`.
11. **Rental date-overlap & future reservation:** Rent machine `today`..`today+3` (machine becomes `LOUE`); verify `GET /api/machines/{id}/disponibilite` returns `false` for `today+1`..`today+2` and `true` for `today+7`..`today+9`; verify booking `today+1`..`today+4` returns `409`, while booking `today+7`..`today+9` succeeds (`201`) and `availableFrom`/`availableTo` filter reflects it.
12. **Rental return & overdue penalty:** Return an overdue `EN_COURS` rental (`dateFinPrevue < today`) -> `statut=TERMINEE`, `penaliteRetard = joursRetard * app.location.penalite-jour`, `montantTotalTTC` updated, machine returns to `DISPONIBLE` (unless another active rental covers today).
13. **Rental cancellation:** Cancel an `EN_COURS` rental via `POST /api/locations/{id}/annuler` -> `statut=ANNULEE`, machine freed if no other active rental covers today; cancelling again returns `409`.
14. **Sale insufficient stock:** Attempt to buy `quantite > quantiteStock` -> `400 VenteInvalideException` and stock remains unchanged.
15. **Sale stock depletion & machine sale:** Buy entire stock of an article (`quantite == quantiteStock`) and 1 `DISPONIBLE` machine -> article `quantiteStock=0, etat=RETIRE`, machine `etat=VENDU`, totals rounded to 2 decimals using catalog prices.
16. **Sale cancellation restores stock:** Call `POST /api/ventes/{id}/annuler` -> `statut=ANNULEE`, article stock restored and `etat=DISPONIBLE`, machine restored to `DISPONIBLE`; cancelling again returns `409`.
17. **Date-range sales filter:** `GET /api/ventes?from=YYYY-MM-DD&to=YYYY-MM-DD` returns matching sales; inverted `to < from` returns `400`.
18. **Audit log verification:** Query `GET /api/audit-logs` as `ADMINISTRATEUR` or `COMPTABLE` -> verify `LOGIN`, `CREATE`, `UPDATE`, `MAINTENANCE`, `RETURN`, and `CANCEL` events exist with correct `actorEmail` and `actorRole`.

---

## 13. Known Gaps and Open Questions

1. **No `PATCH /api/articles-quincaillerie/{id}/stock` endpoint:** Updating stock requires a full `PUT /api/articles-quincaillerie/{id}` with all required fields, and entities have no `@Version` optimistic locking.
2. **No `GET /api/equipements` endpoint:** `Equipement` is an abstract entity with `EquipementRepository`, but there is no controller for it. An MCP server looking up sellable equipment must query both `/api/machines` and `/api/articles-quincaillerie`.
3. **Unpaginated legacy category endpoints:** `GET /api/categories/nom/{nom}` and `GET /api/categories/desc/{description}` return raw `List<CategorieResponseDTO>` instead of `PageResponseDTO`.
4. **Unused `EtatEquipement.AFFECTE` value:** `AFFECTE` exists in `EtatEquipement`, and `VenteService.create` blocks it (only `DISPONIBLE` is sellable), whereas `LocationService.create` only explicitly blocks `VENDU`, `RETIRE`, and `EN_MAINTENANCE` (meaning an `AFFECTE` machine would not be blocked by the state check in `LocationService.create`, and no endpoint sets or clears `AFFECTE`).
5. **`MachineRequestDTO.prixLocationJourHT` nullability mismatch:** `MachineRequestDTO` only annotates `prixLocationJourHT` with `@Positive` (no `@NotNull`), while `Machine.java` defines `@Column(name = "prix_location_jour_ht", nullable = false)`. Omitting `prixLocationJourHT` causes a DB constraint violation (`409 Conflict`).
6. **`EmployeRequestDTO.role` / `EmployeUpdateRequestDTO.role` type:** Both accept `String` rather than `RoleEmploye` enum, so invalid role names produce `IllegalArgumentException` (`400 Bad Request` with raw enum error text) rather than a Bean Validation field error (`details` array), and OpenAPI shows `type: string` instead of an enum list.
7. **`jwt.expiration-ms` has no fallback default:** `application.properties` defines `jwt.expiration-ms=${JWT_EXPIRATION_MS}` without a `:default`, so backend startup fails if `JWT_EXPIRATION_MS` is not provided in `.env` or environment variables.
8. **Rental early/late return pricing ambiguity:** `LocationService.create` computes `montantLocationHT` from `dateDebut` to `dateFinPrevue`, and `terminerLocation` adds `penaliteRetard` on top of that base amount without adjusting `montantLocationHT` if the machine is returned early or late (only `penaliteRetard` is added for late days).
9. **Duplicate name check missing on `CategorieService.update`:** `create` rejects duplicate category names (`409 Conflict`), while `update` does not check if the new name collides with another category.
10. **Audit log writes are synchronous in the caller transaction:** If a business transaction rolls back, its `AuditLog` insert rolls back too; conversely, successful `LOGIN` entries persist even if no mutations follow.
11. **Missing `README` / OpenAPI description for `Vente.statut` legacy nulls:** In `Vente.java`, `statut` is nullable at the column level for backward compatibility with pre-existing rows (`null` is treated as `VALIDEE` in `VenteService`).
12. **OpenAPI `openapi.json` export note:** `openapi.json` was exported directly from `/v3/api-docs` on a running Spring Boot instance (H2 in-memory profile, no source code modified), with the server URL set to the default `http://localhost:8080`.
