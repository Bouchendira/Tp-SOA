# Tp-SOA — Project Documentation

This repository contains the **Gestion Équipement** full-stack application (`gestion-equipement-master`) along with metadata/configuration for a **TP3 Currency Exchange** microservice exercise (`README.txt` and `currency-exchange-service/`).

> **Note:** The `demo/` folder was intentionally excluded from this documentation.

---

## Repository Structure

```text
Tp-SOA/
├── README.txt                              # TP3 instructions (Currency Exchange & Conversion)
├── currency-exchange-service/              # IntelliJ workspace metadata (.idea/workspace.xml)
└── gestion-equipement-master/              # Hardware & Machinery Management System
    ├── pom.xml                             # Spring Boot 4.0.7 / Java 17 Maven project
    ├── src/main/java/com/quincaillerie/gestion_equipement/
    │   ├── config/                         # Security, CORS, OpenAPI, PasswordEncoder, DataInitializer
    │   ├── controller/                     # REST API controllers (/api/*)
    │   ├── dto/                            # Request, Response, and PageResponse DTOs
    │   ├── entity/                         # JPA entities (PostgreSQL)
    │   ├── enums/                          # Domain enumerations
    │   ├── exception/                      # Custom exceptions & GlobalExceptionHandler
    │   ├── repository/                     # Spring Data JPA + Specification repositories
    │   ├── security/                       # JWT utility, filter, UserDetails & 401/403 handlers
    │   ├── service/                        # Business logic & audit logging services
    │   └── util/                           # Pagination utilities
    └── gestion-equipement-frontend/        # Angular 18 frontend prototype (mock JSON data)
        └── src/
            ├── app/
            │   ├── core/                   # Models, guards, and services
            │   ├── features/               # Standalone feature pages
            │   └── shared/                 # Navbar, shell, search bar, status badge
            └── assets/data/                # Seed JSON files for prototype mode
```

---

## 1. Gestion Équipement (`gestion-equipement-master`)

An equipment, hardware store (*quincaillerie*), and machinery rental/sales management system composed of a **Spring Boot REST API** backend and an **Angular 18** frontend prototype.

### 1.1 Tech Stack

- **Backend:** Java 17, Spring Boot `4.0.7`, Spring Data JPA, Spring Security, Bean Validation (`jakarta.validation`), JJWT `0.13.0`, Springdoc OpenAPI `3.0.0` (Swagger UI), Lombok, PostgreSQL, `springboot4-dotenv` (`5.1.0`), H2 (test scope).
- **Frontend:** Angular `18.2`, TypeScript `5.5`, RxJS `7.8`, standalone components with Angular Signals (with SSR configuration present).

---

### 1.2 Domain Model & Entities

The backend models equipment using JPA `JOINED` table inheritance:

- **`Equipement` (abstract base entity):** `id` (UUID), `nom`, `description`, `marque`, `modele`, `prixVenteHT`, `tauxTVA`, `etat` (`EtatEquipement`), `categorie` (`ManyToOne` -> `Categorie`).
  - **`Machine` (extends `Equipement`):** `numeroSerie` (unique), `prixLocationJourHT`, `dateAcquisition`, `intervalleMaintenanceJours`, `caution`.
  - **`ArticleQuincaillerie` (extends `Equipement`):** `quantiteStock`, `unite`, `seuilReappro`, `codeBarre` (unique).
- **`Categorie`:** `id`, `nom`, `description`.
- **`Client`:** `id`, `nom`, `typeClient` (`PARTICULIER` | `ENTREPRISE`), `matriculeFiscal`, `cin`, `telephone`, `email` (unique).
- **`Employe`:** `id`, `nom`, `cin`, `email` (unique), `telephone`, `motDePasse` (BCrypt-hashed), `role` (`RoleEmploye`).
- **`Location`:** `id`, `dateDebut`, `dateFinPrevue`, `dateRetour`, `statut` (`StatutLocation`), `caution`, `penaliteRetard`, `fraisTransport`, `montantLocationHT`, `montantTotalTTC`, `modeLivraison` (`ModeLivraison`), `client`, `machine`, `employe`.
- **`Vente` & `LigneVente`:**
  - `Vente`: `id`, `date`, `modePaiement` (`ModePaiement`), `statut` (`StatutVente`), `fraisTransport`, `montantTotalHT`, `montantTotalTVA`, `montantTotalTTC`, `client`, `employe`, `lignes` (`OneToMany` cascade ALL).
  - `LigneVente`: `id`, `quantite`, `prixUnitaireHT`, `tauxTVA`, `vente`, `equipement`.
- **`AuditLog`:** `id`, `timestamp`, `actorEmail`, `actorRole`, `action`, `entityType`, `entityId`, `details`.

#### Enumerations

| Enum | Values |
| :--- | :--- |
| `EtatEquipement` | `DISPONIBLE`, `LOUE`, `VENDU`, `EN_MAINTENANCE`, `AFFECTE`, `RETIRE` |
| `RoleEmploye` | `ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE` |
| `TypeClient` | `PARTICULIER`, `ENTREPRISE` |
| `StatutLocation` | `EN_COURS`, `TERMINEE`, `ANNULEE` |
| `StatutVente` | `VALIDEE`, `ANNULEE` |
| `ModeLivraison` | `LIVRAISON`, `RETRAIT` |
| `ModePaiement` | `ESPECES`, `CHEQUE`, `VIREMENT`, `CARTE` |

---

### 1.3 Backend Functionalities & REST API

All collection `GET` endpoints return a paginated `PageResponseDTO<T>` (`content`, `page`, `size`, `totalElements`, `totalPages`, `last`) defaulting to `page=0`, `size=20` (capped at `100`).

#### Authentication, RBAC, CORS & OpenAPI
- **Stateless JWT Authentication (`AuthController`, `JwtAuthFilter`, `JwtUtil`):**
  - `POST /api/auth/login` — Authenticates an employee via `email` and `motDePasse` (BCrypt) and returns `{ token, nom, role }`. Also logs a `LOGIN` entry in `AuditLog`.
- **Per-Endpoint Role Enforcement (`SecurityConfig`):**
  - `/api/auth/**`, `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html`: public (`permitAll`).
  - `/api/employes/**`: `ADMINISTRATEUR` only.
  - `GET /api/audit-logs/**`: `ADMINISTRATEUR` and `COMPTABLE`.
  - `GET` on `/api/categories/**`, `/api/machines/**`, `/api/articles-quincaillerie/**`, `/api/clients/**`, `/api/locations/**`, `/api/ventes/**`: all authenticated roles (`ADMINISTRATEUR`, `MAGASINIER`, `AGENT`, `COMPTABLE`, `LECTURE_SEULE`).
  - Write operations (`POST`/`PUT`/`PATCH`/`DELETE`) on `/api/categories/**`, `/api/machines/**`, `/api/articles-quincaillerie/**`: `ADMINISTRATEUR`, `MAGASINIER`.
  - Write operations (`POST`/`PUT`/`PATCH`/`DELETE`) on `/api/clients/**`, `/api/locations/**`, `/api/ventes/**`: `ADMINISTRATEUR`, `AGENT`.
  - `LECTURE_SEULE` and `COMPTABLE` have zero write access.
- **CORS:** Configured via `CorsConfigurationSource` using `app.cors.allowed-origins` (`http://localhost:4200` by default).
- **OpenAPI / Swagger UI:** Configured via `OpenApiConfig` with global `bearerAuth` JWT scheme; exposed at `/swagger-ui.html` and `/v3/api-docs`.
- **Optional Seed Accounts (`DataInitializer`):** When `app.seed.enabled=true` (`APP_SEED_ENABLED=true`) and `employe` table is empty, seeds default accounts (`admin@quincaillerie.tn`, `magasinier@quincaillerie.tn`, `agent@quincaillerie.tn`, `comptable@quincaillerie.tn`, and read-only `agent-ro@quincaillerie.tn` with `LECTURE_SEULE`, password `Password123!`).

#### Categories (`/api/categories`)
- `GET /api/categories?search=&page=0&size=20` — Paginated list with optional `search` across `nom` and `description`.
- `GET /api/categories/{id}`, `GET /api/categories/nom/{nom}`, `GET /api/categories/desc/{description}` — Lookup endpoints.
- `POST /api/categories`, `PUT /api/categories/{id}`, `DELETE /api/categories/{id}` — CRUD with duplicate name check (`409 Conflict`).

#### Machines (`/api/machines`)
- `GET /api/machines?etat=&search=&categorieId=&availableFrom=&availableTo=&page=0&size=20` — Paginated list filterable by state (`DISPONIBLE`, `LOUE`, `EN_MAINTENANCE`, etc.), free-text `search` (`nom`, `marque`, `modele`, `numeroSerie`, category), `categorieId`, and date-range availability (`availableFrom` + `availableTo`).
- `GET /api/machines/{id}/disponibilite?dateDebut=YYYY-MM-DD&dateFin=YYYY-MM-DD` — Checks whether a specific machine is available over a requested date range (checking both current equipment state and overlapping `EN_COURS` rentals).
- `GET /api/machines/{id}`, `POST /api/machines`, `PUT /api/machines/{id}`, `DELETE /api/machines/{id}` — CRUD (new machines initialize to `DISPONIBLE`).
- `POST /api/machines/{id}/maintenance` — Transitions a `DISPONIBLE` machine to `EN_MAINTENANCE` (`409 Conflict` if not `DISPONIBLE`).
- `POST /api/machines/{id}/fin-maintenance` — Transitions an `EN_MAINTENANCE` machine back to `DISPONIBLE`.

#### Hardware Articles (`/api/articles-quincaillerie`)
- `GET /api/articles-quincaillerie?search=&categorieId=&lowStock=&page=0&size=20` — Paginated list with search (`nom`, `marque`, `codeBarre`, category), `categorieId`, and `lowStock=true`.
- `GET /api/articles-quincaillerie/low-stock?page=0&size=20` — Paginated list of articles where `quantiteStock <= COALESCE(seuilReappro, 0)`.
- `GET /api/articles-quincaillerie/{id}`, `POST /api/articles-quincaillerie`, `PUT /api/articles-quincaillerie/{id}`, `DELETE /api/articles-quincaillerie/{id}` — CRUD automatically setting `etat = DISPONIBLE` if `quantiteStock > 0`, else `RETIRE`.

#### Clients (`/api/clients`)
- `GET /api/clients?search=&typeClient=&page=0&size=20` — Paginated list with case-insensitive `search` across `nom`, `email`, `cin`, `matriculeFiscal`, and `telephone`.
- `GET /api/clients/{id}`, `POST /api/clients`, `PUT /api/clients/{id}`, `DELETE /api/clients/{id}` — Full CRUD enforcing `matriculeFiscal` for `ENTREPRISE` and `cin` for `PARTICULIER`.

#### Employees (`/api/employes`, `ADMINISTRATEUR` only)
- `GET /api/employes?search=&role=&page=0&size=20` — Paginated list filterable by `search` (`nom`, `email`, `cin`) and `role`.
- `GET /api/employes/{id}` — Get employee (never exposes password).
- `POST /api/employes` — Create employee with CIN/email uniqueness (`409 Conflict`) and BCrypt hashing.
- `PUT /api/employes/{id}` — Update employee profile, role, and optionally password (only re-hashed when non-blank), with uniqueness validation excluding the edited employee.
- `DELETE /api/employes/{id}` — Delete employee.

#### Rentals / Locations (`/api/locations`)
- `GET /api/locations?statut=&overdue=&clientId=&machineId=&page=0&size=20` — Paginated list supporting `statut`, `overdue=true` (`EN_COURS` with `dateFinPrevue < today`), `clientId`, and `machineId`.
- `GET /api/locations/{id}` — Get rental by ID.
- `POST /api/locations` (`@Transactional`) — Create a rental:
  - Validates `dateFinPrevue > dateDebut`, client & machine existence, and machine state (rejects `VENDU`, `RETIRE`, `EN_MAINTENANCE`).
  - Performs **date-overlap verification** against active `EN_COURS` rentals (allowing future reservations while a machine is rented out today, while blocking overlapping dates and unreturned overdue rentals).
  - Calculates `montantLocationHT` (`days * prixLocationJourHT`) and `montantTotalTTC` (including machine `tauxTVA` and `fraisTransport`).
  - Sets `machine.etat = LOUE` if `dateDebut <= today`.
- `POST /api/locations/{id}/retour` (`@Transactional`) — Return a rental (`EN_COURS` -> `TERMINEE`), compute late penalty (`ChronoUnit.DAYS.between(dateFinPrevue, today) * app.location.penalite-jour`, configurable, default `20.0`), update `montantTotalTTC`, and restore machine to `DISPONIBLE` if no other active rental covers today.
- `POST /api/locations/{id}/annuler` (`@Transactional`) — Cancel an `EN_COURS` rental (`ANNULEE`) and restore machine to `DISPONIBLE` if no other active rental covers today.

#### Sales / Ventes (`/api/ventes`)
- `GET /api/ventes?from=&to=&clientId=&modePaiement=&statut=&page=0&size=20` — Paginated list filterable by date range (`from`..`to`), `clientId`, `modePaiement`, and `statut`.
- `GET /api/ventes/{id}` — Get sale by ID.
- `POST /api/ventes` (`@Transactional`) — Create a multi-line sale (`statut = VALIDEE`), rejecting equipment not in `DISPONIBLE` state, computing HT/TVA/TTC from authoritative entity prices, marking sold `Machine`s as `VENDU` (quantity must be 1), and decrementing `ArticleQuincaillerie` stock (`RETIRE` at 0).
- `POST /api/ventes/{id}/annuler` (`@Transactional`) — Cancel/refund a `VALIDEE` sale (`statut = ANNULEE`), restoring `ArticleQuincaillerie` stock (`DISPONIBLE`) and restoring sold `Machine`s from `VENDU` back to `DISPONIBLE`.

#### Audit Logs (`/api/audit-logs`, `ADMINISTRATEUR` & `COMPTABLE`)
- `GET /api/audit-logs?actorEmail=&entityType=&action=&from=&to=&page=0&size=20` — Paginated audit trail recording `LOGIN`, `CREATE`, `UPDATE`, `DELETE`, `MAINTENANCE`, `END_MAINTENANCE`, `RETURN`, and `CANCEL` actions with actor email and role.

#### Global Exception Handling (`GlobalExceptionHandler`)
Formats `ErrorResponseDTO` (`timestamp`, `status`, `error`, `message`, `details`) for `400 Bad Request`, `401 Unauthorized`, `403 Forbidden`, `404 Not Found`, `409 Conflict`, and `500 Internal Server Error`.

---

### 1.4 Frontend Functionalities (`gestion-equipement-frontend`)

The Angular 18 application is currently a **functional prototype** operating on in-memory seed data loaded from `src/assets/data/*.json` via `MockCrudService<T>`.

- **Authentication (`/login`):** Mock login against `employes.json` storing session in `localStorage` (`isPlatformBrowser` guarded for SSR). Demo accounts (password `Password123!`): `admin@quincaillerie.tn`, `magasinier@quincaillerie.tn`, `agent@quincaillerie.tn`, `comptable@quincaillerie.tn`.
- **Guards (`auth.guard.ts`):** `authGuard` protects authenticated routes; `roleGuard(RoleEmploye.ADMINISTRATEUR)` restricts `/employes`.
- **Pages:**
  - `/dashboard`: 5 KPI cards (available machines, ongoing rentals, low-stock articles, clients, sales this month) + active rentals table.
  - `/categories`, `/machines` (with maintenance toggles), `/articles` (with low-stock indicator), `/clients` (with conditional CIN / Matricule fiscal fields), `/locations` (with return action), `/ventes` (with live HT/TVA/TTC line-item calculator), and `/employes` (Admin only).
- **Prototype Notes:** Changes are held in memory only; see `gestion-equipement-frontend/README.md` for wiring instructions to the Spring Boot API.

---

### 1.5 Running `gestion-equipement-master`

#### Backend (Spring Boot)
Configure environment variables (e.g., via `.env` using `springboot4-dotenv`):
```properties
DB_URL=jdbc:postgresql://localhost:5432/gestion_equipement
DB_USERNAME=postgres
DB_PASSWORD=your_password
JWT_SECRET=your_256_bit_secret_key
JWT_EXPIRATION_MS=86400000
LOCATION_PENALITE_JOUR=20.0
CORS_ALLOWED_ORIGINS=http://localhost:4200
APP_SEED_ENABLED=true
```
Run from `gestion-equipement-master/`:
```bash
./mvnw spring-boot:run
```
*(On Windows: `mvnw.cmd spring-boot:run`, ensuring `JAVA_HOME` is set.)*

Swagger UI will be available at `http://localhost:8080/swagger-ui.html`.

#### Frontend (Angular)
From `gestion-equipement-master/gestion-equipement-frontend/`:
```bash
npm install
npm start
```
Open `http://localhost:4200`.

---

## 2. Currency Exchange Exercise (`README.txt` & `currency-exchange-service/`)

- `README.txt` documents a TP3 two-microservice architecture:
  - **Part A — `currency-exchange-service` (port `8000`):** Exposes `GET /currency-exchange-sample/fromCurrency/{fromCurrency}/toCurrency/{toCurrency}` with exchange rates `USD->TND=7`, `INR->TND=0.013`, `EUR->INR=82`, `AUD->INR=54`.
  - **Part B — `currency-conversion-service` (port `8100`):** Calls the exchange service on `localhost:8000` and multiplies the rate by quantity via `GET http://localhost:8100/currency-conversion/from/USD/to/TND/quantity/10`.
- **Current workspace state:** `currency-exchange-service/` currently contains only IntelliJ project metadata (`.idea/workspace.xml` referencing `com.gfg.microservices.currencyexchangesampleservice.CurrencyExchangeSampleServiceApplication`); no Java source files for `currency-exchange-service` or `currency-conversion-service` are present outside the excluded `demo/` directory.
