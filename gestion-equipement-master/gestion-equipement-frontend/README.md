# Gestion Equipement - Frontend

Angular frontend for the equipment-management application. The business API
uses port `8085`; the AI assistant API is a separate service on port `8081`.
The files under `src/assets/data/` are not used by the application.

## Run the services

1. Configure the Spring Boot business API environment in the parent project
   (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET`, and
   `JWT_EXPIRATION_MS`), then start it from the backend project root:

   ```powershell
   .\mvnw.cmd spring-boot:run
   ```

2. Start the Spring AI chat server separately on port `8081`, using that
   server project's own run instructions and configuration.
3. Check `src/environments/environment.ts`:
   - `apiUrl` defaults to `http://localhost:8085/api`.
   - `chatApiUrl` defaults to `http://localhost:8081`.
4. Configure CORS on each server to allow the Angular origin
   `http://localhost:4200`. The Angular app does not attach the business JWT
   to requests sent to the separate chat server.
5. From this directory, install dependencies and start Angular:

   ```powershell
   npm install
   npm start
   ```

   Open `http://localhost:4200` and sign in with a backend employee account.

## Assistant chat

The floating Assistant QM widget is mounted in the authenticated application
shell and posts `{ "q": "..." }` to `POST http://localhost:8081/ask`. The
service expects a plain-text response, applies a 60-second timeout, reports
connection/empty-response errors, and supports retrying a failed request.
Only the latest eight visible messages from the current context are included
in a request to give the stateless `q` API enough follow-up context; changing
or clearing the quick-action mode starts a new context boundary.

Quick-action modes map to the MCP tools documented in `mcpTools.md`:

| Mode | MCP tool capabilities |
| --- | --- |
| `+ Location` | `list_rentals`, `list_overdue_rentals`, `get_rental`, `search_machines`, `check_machine_availability`, `find_free_machines_for_dates`, `search_clients`, `get_client`, `create_rental`, `return_rental`, `cancel_rental` |
| `+ Vente` | `list_sales`, `get_sale`, `search_articles`, `search_machines`, `search_clients`, `get_client`, `create_sale`, `cancel_sale` |
| `Stock bas` | `search_articles`, `list_low_stock_articles`, `update_article_stock`, `create_article` |
| `+ Client` | `search_clients`, `get_client`, `create_client` |

Hidden mode instructions replace one another and are not rendered as chat
messages. They direct the assistant to use only the mapped capabilities and
follow the MCP `confirmed` preview/confirmation gate for writes. The mapper
does not list a client-update or article-delete tool, so the assistant is
instructed to report those limitations. Because `/ask` returns plain text,
the UI displays text responses and does not fabricate structured success or
destructive-action cards. Reliable machine-enforced confirmation and
structured action/result cards would require corresponding backend API
support; a frontend prompt alone is not a security boundary.

## Existing pages and business API

| Page | API functionality |
| --- | --- |
| Login | `POST /api/auth/login` |
| Dashboard | Reads machines, articles, clients, locations, and sales |
| Categories | `GET/POST/PUT/DELETE /api/categories` |
| Machines | `GET/POST/PUT/DELETE /api/machines`, maintenance actions |
| Quincaillerie | `GET/POST/PUT/DELETE /api/articles-quincaillerie` |
| Clients | `GET/POST/PUT/DELETE /api/clients` |
| Locations | `GET/POST /api/locations`, return and cancellation actions |
| Sales | `GET/POST /api/ventes`, cancellation action |
| Employees | `GET/POST/PUT/DELETE /api/employes` (administrator only) |

List services load the backend's paged results so existing client-side search
filters the full result set. API validation errors and operation outcomes are
shown in the UI. Write controls follow backend role permissions.

The business API also exposes audit logs, low-stock search, and date-range
machine availability, but the existing pages do not provide dedicated
controls for those features.
