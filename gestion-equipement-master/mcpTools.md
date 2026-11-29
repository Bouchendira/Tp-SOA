# MCP Server Functionality

This document lists what the `McpServer` module can do, based on the current code in `McpServer/src/main/java/org/example/mcpserver`.

## Overview

- Exposes MCP tools for reading and writing data in the Gestion Equipement backend.
- Uses backend login (`/api/auth/login`) and a cached JWT token for authenticated API calls.
- Supports MCP transport in streamable mode, and STDIO mode is also supported/tested.
- Write tools use a confirmation gate: when `confirmed` is missing or `false`, they return a preview and do not modify data.

## Global Behavior

### Authentication and API access

- Logs in with configured employee credentials.
- Caches JWT in memory.
- Refreshes token proactively when close to expiry.
- On HTTP `401`, retries once after re-login for GET/read flow.

### Validation defaults

- `page` default: `0`
- `size` default: `10`
- `size` max: `100`
- UUID/date/enum fields are validated before backend calls.

### Write safety

- Write tools are designed to be property-gated by `gestion.tools.write-enabled`.
- Write actions return a structured preview when not confirmed.

## Read Tools (non-destructive)

### Category tools

#### `list_categories`
- Purpose: list/search categories; used to resolve category IDs.
- Inputs:
  - `search` (optional)
  - `page` (optional, >= 0)
  - `size` (optional, 1..100)

### Machine tools

#### `search_machines`
- Purpose: search machines with optional filters.
- Inputs:
  - `etat` (optional enum)
  - `search` (optional)
  - `categorieId` (optional UUID)
  - `availableFrom`, `availableTo` (optional date range)
  - `page`, `size` (optional)
- Rules:
  - date range must be complete when used
  - `availableTo` must be on/after `availableFrom`

#### `check_machine_availability`
- Purpose: check if one machine is available for a date range.
- Inputs:
  - `machineId` (required UUID)
  - `dateDebut` (required date)
  - `dateFin` (required date)
- Rule: `dateFin` must be on/after `dateDebut`.

#### `find_free_machines_for_dates`
- Purpose: find available machines in a date range.
- Inputs:
  - `dateDebut` (required)
  - `dateFin` (required)
  - `categoryQuery` (optional)
  - `search` (optional)
  - `page`, `size` (optional)
- Behavior: resolves category, lists candidates, then checks availability.

#### `get_machine`
- Purpose: fetch one machine by ID.
- Inputs: `id` (required UUID)

### Article tools

#### `search_articles`
- Purpose: search/list articles.
- Inputs:
  - `search` (optional)
  - `categorieId` (optional UUID)
  - `lowStock` (optional boolean)
  - `page`, `size` (optional)

#### `list_low_stock_articles`
- Purpose: list articles below restock threshold.
- Inputs: `page`, `size` (optional)

### Client tools

#### `search_clients`
- Purpose: search clients by name/email/CIN/tax ID/phone.
- Inputs:
  - `search` (optional)
  - `typeClient` (optional enum: `PARTICULIER`, `ENTREPRISE`)
  - `page`, `size` (optional paging)
- Note: `page` and `size` must be numbers in tool-call JSON.

#### `get_client`
- Purpose: fetch one client by ID.
- Inputs: `id` (required UUID)

### Rental tools

#### `list_rentals`
- Purpose: list/search rentals.
- Inputs:
  - `statut` (optional enum)
  - `overdue` (optional boolean)
  - `clientId` (optional UUID)
  - `machineId` (optional UUID)
  - `page`, `size` (optional)

#### `list_overdue_rentals`
- Purpose: list overdue in-progress rentals.
- Inputs: `page`, `size` (optional)

#### `get_rental`
- Purpose: fetch one rental by ID.
- Inputs: `id` (required UUID)

### Sale tools

#### `list_sales`
- Purpose: list/search sales.
- Inputs:
  - `from`, `to` (optional dates)
  - `clientId` (optional UUID)
  - `modePaiement` (optional enum)
  - `statut` (optional enum)
  - `page`, `size` (optional)
- Rule: `to` must be on/after `from`.

#### `get_sale`
- Purpose: fetch one sale by ID.
- Inputs: `id` (required UUID)

### Audit tools

#### `list_audit_logs`
- Purpose: query audit logs.
- Inputs:
  - `actorEmail`, `entityType`, `action` (optional)
  - `from`, `to` (optional ISO datetime)
  - `page`, `size` (optional)
- Notes:
  - access is role-limited on backend side
  - `to` must be on/after `from`

## Write Tools (confirmation required)

All write tools below require `confirmed=true` to execute.
If `confirmed` is `false` or omitted, they return a preview payload and do not call mutating backend endpoints.

### Client write tools

#### `create_client`
- Purpose: create a client.
- Inputs:
  - `nom` (required)
  - `typeClient` (required enum)
  - `cin` (required for `PARTICULIER`)
  - `matriculeFiscal` (required for `ENTREPRISE`)
  - `telephone`, `email` (optional)
  - `confirmed` (required)

### Rental write tools

#### `create_rental`
- Purpose: create a rental contract.
- Inputs:
  - `clientId`, `machineId` (required UUID)
  - `dateDebut`, `dateFinPrevue` (required dates)
  - `caution`, `fraisTransport` (optional, >= 0)
  - `modeLivraison` (optional enum)
  - `confirmed` (required)
- Rule: `dateFinPrevue` must be strictly after `dateDebut`.

#### `return_rental`
- Purpose: mark a rental as returned.
- Inputs: `rentalId` (required UUID), `confirmed` (required)

#### `cancel_rental`
- Purpose: cancel a rental.
- Inputs: `rentalId` (required UUID), `confirmed` (required)

### Sale write tools

#### `create_sale`
- Purpose: create a sale.
- Inputs:
  - `clientId` (required UUID)
  - `modePaiement` (required enum)
  - `fraisTransport` (optional, >= 0)
  - `lignes` (required, non-empty list of items)
  - `confirmed` (required)
- `lignes` item fields:
  - `equipementId` (required UUID)
  - `quantite` (required, >= 1)

#### `cancel_sale`
- Purpose: cancel a sale.
- Inputs: `saleId` (required UUID), `confirmed` (required)

### Machine write tools

#### `start_machine_maintenance`
- Purpose: put a machine into maintenance state.
- Inputs: `machineId` (required UUID), `confirmed` (required)

#### `end_machine_maintenance`
- Purpose: complete maintenance and restore machine state.
- Inputs: `machineId` (required UUID), `confirmed` (required)

### Article write tools

#### `create_article`
- Purpose: create an article/product.
- Inputs:
  - `nom` (required)
  - `description`, `marque`, `modele`, `unite`, `codeBarre` (optional)
  - `prixVenteHT` (required, > 0)
  - `tauxTVA` (required, >= 0)
  - `categorieId` (required UUID)
  - `quantiteStock` (required, >= 0)
  - `seuilReappro` (optional, >= 0)
  - `confirmed` (required)

#### `update_article_stock`
- Purpose: set article stock quantity.
- Inputs: `articleId` (required UUID), `quantiteStock` (required, >= 0), `confirmed` (required)
- Behavior: reads current article and sends full update with modified stock.

## Notes and known constraints

- Some docs/config defaults may differ across files (for example backend base URL or write-tools enablement default). Use runtime config as source of truth.
- For tool calls, type correctness matters (for example use numeric JSON values for paging fields).

