import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, TimeoutError, catchError, map, throwError, timeout } from 'rxjs';
import { environment } from '../../../environments/environment';
import {
  AssistantChatMessage,
  AssistantMode,
  AssistantModeOption,
} from '../models/assistant-chat.model';
import { getApiErrorMessage } from './api-error';

const GENERAL_CONTEXT = `You are Assistant QM for Gestion Equipement. Available MCP tools are list_categories, search_machines, check_machine_availability, find_free_machines_for_dates, get_machine, search_articles, list_low_stock_articles, search_clients, get_client, list_rentals, list_overdue_rentals, get_rental, list_sales, get_sale, list_audit_logs, create_client, create_rental, return_rental, cancel_rental, create_sale, cancel_sale, start_machine_maintenance, end_machine_maintenance, create_article, and update_article_stock. When a quick-action context is active, use only its listed subset. Never invent records, IDs, customers, equipment, dates, prices, stock, availability, or completed actions. State limitations when a required MCP capability is unavailable. Use actual MCP tool results to verify any claim that an operation succeeded.

WRITE SAFETY: All MCP write tools require confirmed=true. First call a write tool with confirmed=false to obtain its preview. Show the exact preview and ask the user to confirm explicitly. Only after an unambiguous confirmation for that exact preview may you call it with confirmed=true. Never treat a request to prepare, explain, or preview as confirmation. Never claim a change occurred unless the tool result confirms it.`;

export const ASSISTANT_MODES: AssistantModeOption[] = [
  {
    id: 'location',
    label: '+ Location',
    prompt: `Focus on rental/location work.
Available read tools: list_rentals, list_overdue_rentals, get_rental, search_machines, check_machine_availability, find_free_machines_for_dates, search_clients, get_client.
Available write tools: create_rental, return_rental, cancel_rental.
Ask for missing required details before acting. Check machine/date availability when relevant. Follow the write safety policy and verify tool results.`,
  },
  {
    id: 'vente',
    label: '+ Vente',
    prompt: `Focus on sales.
Available read tools: list_sales, get_sale, search_articles, search_machines, search_clients, get_client.
Available write tools: create_sale, cancel_sale.
Verify article/equipment, stock, quantity, and customer from tool results when relevant. Ask for missing required details before acting. Follow the write safety policy and verify tool results.`,
  },
  {
    id: 'stock',
    label: 'Stock bas',
    prompt: `Focus on inventory and stock.
Available read tools: search_articles, list_low_stock_articles.
Available write tools: update_article_stock, create_article.
Use actual backend stock and thresholds; never infer or invent quantities or stock status. There is no article-delete tool in the available MCP capabilities. Follow the write safety policy and verify tool results.`,
  },
  {
    id: 'client',
    label: '+ Client',
    prompt: `Focus on customer management.
Available read tools: search_clients, get_client.
Available write tools: create_client.
Ask for required customer information before creation and do not invent customer or personal data. No customer-update or customer-delete tool is available; explain this limitation instead of claiming to perform those actions. Follow the write safety policy and verify tool results.`,
  },
  {
    id: 'machines',
    label: 'Machines',
    prompt: `Focus on machine inventory, identification, and date availability.
Available read tools: search_machines, get_machine, check_machine_availability, find_free_machines_for_dates.
Check date ranges and actual tool results. Ask for a machine identifier or date range when needed. This context does not include machine create, update, or delete tools.`,
  },
  {
    id: 'maintenance',
    label: 'Maintenance',
    prompt: `Focus on machine maintenance.
Available read tools: search_machines, get_machine.
Available write tools: start_machine_maintenance, end_machine_maintenance.
Inspect the machine and current state before acting. Ask for the machine identity if missing. Follow the write safety policy and verify the tool result; do not claim maintenance changed without confirmation from the tool.`,
  },
  {
    id: 'categories',
    label: 'Catégories',
    prompt: `Focus on category lookup and resolving category IDs.
Available read tool: list_categories.
This context is read-only: there are no category create, update, or delete MCP tools. Use categories returned by the tool and never invent category IDs.`,
  },
  {
    id: 'audit',
    label: 'Audit',
    prompt: `Focus on searching the audit log.
Available read tool: list_audit_logs.
Ask for useful filters such as actor, entity, action, or time range. Audit access is restricted to administrator/accountant roles; if access is denied, explain that restriction and do not suggest bypassing it. This context is read-only.`,
  },
];

const MAX_HISTORY_MESSAGES = 8;
const REQUEST_TIMEOUT_MS = 180_000;

@Injectable({ providedIn: 'root' })
export class AssistantChatService {
  private readonly http = inject(HttpClient);

  ask(
    query: string,
    mode: AssistantMode | null,
    history: AssistantChatMessage[]
  ): Observable<string> {
    const request = {
      q: this.buildPrompt(query, mode, history),
    };

    return this.http
      .post(`${environment.chatApiUrl}/ask`, request, { responseType: 'text' })
      .pipe(
        timeout({ first: REQUEST_TIMEOUT_MS }),
        map((answer) => answer.trim()),
        map((answer) => {
          if (!answer) {
            throw new Error('L’assistant a renvoye une reponse vide. Vous pouvez reessayer.');
          }
          return answer;
        }),
        catchError((error: unknown) =>
          throwError(() =>
            error instanceof TimeoutError
              ? new Error('Le delai de reponse est depasse. Verifiez le serveur puis reessayez.')
              : error instanceof Error && !(error instanceof TypeError)
                ? error
                : new Error(getApiErrorMessage(error))
          )
        )
      );
  }

  private buildPrompt(
    query: string,
    mode: AssistantMode | null,
    history: AssistantChatMessage[]
  ): string {
    const selectedMode = ASSISTANT_MODES.find((option) => option.id === mode);
    const conversation = history
      .filter((message) => !message.failed)
      .slice(-MAX_HISTORY_MESSAGES)
      .map((message) => `${message.role === 'user' ? 'USER' : 'ASSISTANT'}: ${message.content}`)
      .join('\n');

    return [
      GENERAL_CONTEXT,
      selectedMode ? `ACTIVE QUICK-ACTION CONTEXT (${selectedMode.label}):\n${selectedMode.prompt}` : '',
      conversation ? `RECENT CONVERSATION:\n${conversation}` : '',
      `USER REQUEST:\n${query}`,
    ]
      .filter(Boolean)
      .join('\n\n');
  }
}
