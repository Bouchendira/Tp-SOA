import { AfterViewChecked, Component, ElementRef, HostListener, ViewChild, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import {
  AssistantChatMessage,
  AssistantMode,
} from '../../../core/models/assistant-chat.model';
import {
  ASSISTANT_MODES,
  AssistantChatService,
} from '../../../core/services/assistant-chat.service';
import { getApiErrorMessage } from '../../../core/services/api-error';

@Component({
  selector: 'app-assistant-chat',
  standalone: true,
  imports: [CommonModule, FormsModule],
  template: `
    @if (isOpen()) {
      <section class="assistant-panel" role="dialog" aria-label="Assistant QM">
        <header class="assistant-header">
          <span class="assistant-icon" aria-hidden="true">✦</span>
          <div class="assistant-heading">
            <div class="assistant-title-row">
              <strong>Assistant QM</strong>
              <span class="connection" [class.offline]="connectionState() === 'offline'">
                <span class="connection-dot"></span>{{ connectionLabel() }}
              </span>
            </div>
            <span class="assistant-subtitle">Inventaire, locations fournisseurs, achats &amp; fournisseurs</span>
          </div>
          <button class="header-button" type="button" aria-label="Effacer la conversation" title="Effacer la conversation" [disabled]="isLoading()" (click)="resetConversation()">↻</button>
          <button class="header-button close-button" type="button" aria-label="Fermer l'assistant" (click)="isOpen.set(false)">×</button>
        </header>

        <div class="conversation" #conversation aria-live="polite">
          @if (activeMode(); as mode) {
            <div class="mode-indicator">
              <span>Aide sur : {{ modeLabel(mode) }}</span>
              <button type="button" aria-label="Quitter le contexte" title="Quitter le contexte" (click)="clearMode()">×</button>
            </div>
          }

          @if (messages().length === 0) {
            <div class="welcome">
              <span class="welcome-mark" aria-hidden="true">✦</span>
              <p>Posez une question ou choisissez un raccourci pour commencer.</p>
            </div>
          }

          @for (message of messages(); track message.id) {
            <div class="message-row" [class.user-row]="message.role === 'user'">
              <div class="message-bubble" [class.user-bubble]="message.role === 'user'" [class.error-bubble]="message.failed">
                <p>{{ message.content }}</p>
                @if (message.failed && message.retryQuery) {
                  <button class="retry-button" type="button" (click)="retry(message)">Réessayer</button>
                }
              </div>
            </div>
          }

          @if (isLoading()) {
            <div class="message-row">
              <div class="message-bubble typing" role="status" aria-label="Assistant en train de repondre">
                <span></span><span></span><span></span>
              </div>
            </div>
          }
        </div>

        <footer class="assistant-footer">
          <div class="quick-actions" aria-label="Actions rapides">
            @for (mode of modes; track mode.id) {
              <button
                class="quick-action"
                [class.selected]="activeMode() === mode.id"
                [attr.aria-pressed]="activeMode() === mode.id"
                [disabled]="isLoading()"
                type="button"
                (click)="selectMode(mode.id)"
              >{{ modeLabel(mode.id) }}</button>
            }
          </div>
          <div class="composer">
            <textarea
              [(ngModel)]="draft"
              [disabled]="isLoading()"
              placeholder="Demandez une action ou tapez /..."
              aria-label="Votre message"
              rows="1"
              (keydown.enter)="handleEnter($event)"
            ></textarea>
            <button
              class="send-button"
              type="button"
              aria-label="Envoyer le message"
              [disabled]="isLoading() || !draft.trim()"
              (click)="send()"
            >➤</button>
          </div>
        </footer>
      </section>
    } @else {
      <button class="assistant-launcher" type="button" aria-label="Ouvrir Assistant QM" (click)="isOpen.set(true)">
        <span class="assistant-icon" aria-hidden="true">✦</span>
        <span>Assistant IA</span>
        <span class="launcher-shortcut" aria-hidden="true">⌘K</span>
      </button>
    }
  `,
  styles: [`
    :host {
      position: fixed;
      right: 22px;
      bottom: 20px;
      z-index: 60;
      font-family: var(--font-body);
    }
    .assistant-panel {
      display: flex;
      flex-direction: column;
      width: 360px;
      height: min(520px, calc(100dvh - 40px));
      overflow: hidden;
      border: 1px solid var(--border-strong);
      border-radius: 12px;
      background: var(--surface);
      box-shadow: var(--shadow-2);
    }
    .assistant-header {
      display: flex;
      align-items: center;
      gap: 9px;
      min-height: 54px;
      padding: 9px 10px;
      color: #fff;
      background: var(--ink);
    }
    .assistant-icon, .welcome-mark {
      display: inline-flex;
      flex: 0 0 auto;
      align-items: center;
      justify-content: center;
      width: 28px;
      height: 28px;
      border-radius: 7px;
      color: #fff;
      background: var(--accent);
      font-size: 17px;
    }
    .assistant-heading { display: flex; min-width: 0; flex: 1; flex-direction: column; gap: 2px; }
    .assistant-title-row { display: flex; align-items: center; gap: 8px; }
    .assistant-title-row strong { font-family: var(--font-display); font-size: 16px; }
    .connection { display: inline-flex; align-items: center; gap: 4px; color: #a9e3b4; font-size: 10px; white-space: nowrap; }
    .connection.offline { color: #ffb6b6; }
    .connection-dot { width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
    .assistant-subtitle { overflow: hidden; color: rgba(255,255,255,.66); font-size: 10px; text-overflow: ellipsis; white-space: nowrap; }
    .header-button {
      width: 25px;
      height: 27px;
      border: 0;
      border-radius: 5px;
      color: rgba(255,255,255,.75);
      background: transparent;
      cursor: pointer;
      font-size: 18px;
      line-height: 1;
    }
    .header-button:hover { color: #fff; background: rgba(255,255,255,.12); }
    .conversation {
      display: flex;
      flex: 1;
      flex-direction: column;
      gap: 10px;
      overflow-y: auto;
      padding: 14px 12px;
      background: linear-gradient(160deg, #fff 0%, #f2f7fa 100%);
      overscroll-behavior: contain;
    }
    .welcome { display: flex; flex: 1; align-items: center; justify-content: center; flex-direction: column; gap: 10px; color: var(--muted); text-align: center; }
    .welcome p { max-width: 230px; margin: 0; font-size: 12px; }
    .welcome-mark { width: 36px; height: 36px; font-size: 20px; }
    .mode-indicator {
      display: flex;
      align-self: flex-start;
      align-items: center;
      gap: 6px;
      padding: 4px 8px;
      border: 1px solid var(--accent-soft);
      border-radius: 999px;
      color: var(--ink-soft);
      background: #f2f8f5;
      font-size: 10px;
    }
    .mode-indicator button { border: 0; color: var(--muted); background: transparent; cursor: pointer; font-size: 15px; line-height: 1; }
    .message-row { display: flex; justify-content: flex-start; }
    .user-row { justify-content: flex-end; }
    .message-bubble {
      max-width: 88%;
      padding: 8px 10px;
      border: 1px solid var(--border);
      border-radius: 11px 11px 11px 3px;
      background: #fff;
      box-shadow: var(--shadow-1);
      color: var(--ink);
      overflow-wrap: anywhere;
    }
    .message-bubble p { margin: 0; font-size: 11.5px; line-height: 1.45; white-space: pre-wrap; }
    .user-bubble { border-color: var(--ink); border-radius: 11px 11px 3px 11px; color: #fff; background: var(--ink); }
    .error-bubble { border-color: #efb4b4; color: var(--danger); background: #fff7f7; }
    .retry-button { margin-top: 7px; padding: 3px 7px; border: 1px solid var(--border); border-radius: 4px; color: var(--ink); background: #fff; cursor: pointer; font-size: 10px; }
    .typing { display: flex; align-items: center; gap: 4px; min-width: 48px; }
    .typing span { width: 5px; height: 5px; border-radius: 50%; background: var(--muted); animation: typing 1s infinite ease-in-out; }
    .typing span:nth-child(2) { animation-delay: .15s; }
    .typing span:nth-child(3) { animation-delay: .3s; }
    @keyframes typing { 0%, 60%, 100% { opacity: .35; transform: translateY(0); } 30% { opacity: 1; transform: translateY(-3px); } }
    .assistant-footer { padding: 8px; border-top: 1px solid var(--border); background: #fff; }
    .quick-actions { display: flex; flex-wrap: nowrap; gap: 5px; margin-bottom: 8px; overflow-x: auto; padding-bottom: 2px; scrollbar-width: thin; }
    .quick-action {
      padding: 5px 8px;
      flex: 0 0 auto;
      border: 1px solid var(--border);
      border-radius: 999px;
      color: var(--ink-soft);
      background: #f3f7fa;
      cursor: pointer;
      font-size: 10px;
      transition: background .12s, border-color .12s;
    }
    .quick-action:hover, .quick-action.selected { border-color: var(--accent); background: var(--accent-soft); }
    .composer { display: flex; align-items: flex-end; gap: 6px; }
    .composer textarea {
      flex: 1;
      min-width: 0;
      min-height: 34px;
      max-height: 100px;
      resize: vertical;
      padding: 9px 10px;
      border: 1px solid var(--border);
      border-radius: 6px;
      color: var(--ink);
      background: #f8fbfc;
      font-size: 11px;
      line-height: 1.35;
    }
    .composer textarea:focus { border-color: var(--accent); outline: 0; }
    .send-button {
      display: inline-flex;
      align-items: center;
      justify-content: center;
      width: 34px;
      height: 34px;
      border: 0;
      border-radius: 6px;
      color: #fff;
      background: var(--accent);
      cursor: pointer;
      font-size: 16px;
    }
    .send-button:disabled { opacity: .45; cursor: not-allowed; }
    .assistant-launcher {
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 7px 12px 7px 8px;
      border: 1px solid rgba(255,255,255,.14);
      border-radius: 999px;
      color: #fff;
      background: var(--ink);
      box-shadow: var(--shadow-2);
      cursor: pointer;
      font-size: 12px;
      font-weight: 600;
    }
    .assistant-launcher .assistant-icon { width: 24px; height: 24px; border-radius: 50%; font-size: 14px; }
    .launcher-shortcut { padding-left: 6px; color: rgba(255,255,255,.58); font-family: var(--font-mono); font-size: 9px; }
    @media (max-width: 600px) {
      :host { right: 10px; bottom: 10px; }
      .assistant-panel { width: min(380px, calc(100vw - 20px)); height: min(620px, calc(100dvh - 20px)); }
    }
    @media (prefers-reduced-motion: reduce) {
      *, *::before, *::after { animation-duration: .01ms !important; scroll-behavior: auto !important; }
    }
  `],
})
export class AssistantChatComponent implements AfterViewChecked {
  @ViewChild('conversation') private conversation?: ElementRef<HTMLDivElement>;

  readonly modes = ASSISTANT_MODES;
  readonly isOpen = signal(false);
  readonly isLoading = signal(false);
  readonly messages = signal<AssistantChatMessage[]>([]);
  readonly activeMode = signal<AssistantMode | null>(null);
  readonly connectionState = signal<'unknown' | 'connecting' | 'connected' | 'offline'>('unknown');
  draft = '';

  private readonly assistant = inject(AssistantChatService);
  private historyStart = 0;
  private shouldScroll = false;

  ngAfterViewChecked(): void {
    if (this.shouldScroll && this.conversation) {
      this.conversation.nativeElement.scrollTo({
        top: this.conversation.nativeElement.scrollHeight,
        behavior: 'smooth',
      });
      this.shouldScroll = false;
    }
  }

  @HostListener('document:keydown', ['$event'])
  handleShortcut(event: KeyboardEvent): void {
    if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
      event.preventDefault();
      this.isOpen.update((open) => !open);
    }
  }

  connectionLabel(): string {
    switch (this.connectionState()) {
      case 'connected':
        return 'Connecté';
      case 'connecting':
        return 'Connexion...';
      case 'offline':
        return 'Indisponible';
      default:
        return 'À la demande';
    }
  }

  modeLabel(mode: AssistantMode): string {
    const labels: Record<AssistantMode, string> = {
      location: '+ Location fournisseur',
      vente: '+ Achat',
      stock: 'Stock bas',
      client: '+ Fournisseur',
      machines: 'Materiel informatique',
      maintenance: 'Maintenance',
      categories: 'Categories',
      audit: 'Audit',
    };
    return labels[mode];
  }

  selectMode(mode: AssistantMode): void {
    this.activeMode.set(mode);
    this.historyStart = this.messages().length;
    this.shouldScroll = true;
  }

  clearMode(): void {
    this.activeMode.set(null);
    this.historyStart = this.messages().length;
  }

  resetConversation(): void {
    this.messages.set([]);
    this.activeMode.set(null);
    this.historyStart = 0;
    this.connectionState.set('unknown');
    this.shouldScroll = true;
  }

  handleEnter(event: Event): void {
    if (!(event instanceof KeyboardEvent)) {
      return;
    }
    if (!event.shiftKey) {
      event.preventDefault();
      this.send();
    }
  }

  send(): void {
    const query = this.draft.trim();
    if (!query || this.isLoading()) {
      return;
    }

    const history = this.visibleHistory();
    const mode = this.activeMode();
    this.messages.update((messages) => [
      ...messages,
      { id: crypto.randomUUID(), role: 'user', content: query },
    ]);
    this.draft = '';
    this.ask(query, mode, history);
  }

  retry(message: AssistantChatMessage): void {
    if (!message.retryQuery || this.isLoading()) {
      return;
    }
    this.messages.update((messages) => messages.filter((item) => item.id !== message.id));
    this.ask(
      message.retryQuery,
      message.retryMode ?? null,
      message.retryHistory ?? []
    );
  }

  private visibleHistory(): AssistantChatMessage[] {
    return this.messages()
      .slice(this.historyStart)
      .filter((message) => !message.failed);
  }

  private ask(
    query: string,
    mode: AssistantMode | null,
    history: AssistantChatMessage[]
  ): void {
    this.isLoading.set(true);
    this.connectionState.set('connecting');
    this.shouldScroll = true;

    this.assistant.ask(query, mode, history).subscribe({
      next: (answer) => {
        this.messages.update((messages) => [
          ...messages,
          { id: crypto.randomUUID(), role: 'assistant', content: answer },
        ]);
        this.connectionState.set('connected');
        this.isLoading.set(false);
        this.shouldScroll = true;
      },
      error: (error: unknown) => {
        const explanation = getApiErrorMessage(error);
        this.messages.update((messages) => [
          ...messages,
          {
            id: crypto.randomUUID(),
            role: 'assistant',
            content: explanation,
            failed: true,
            retryQuery: query,
            retryHistory: history,
            retryMode: mode,
          },
        ]);
        this.connectionState.set('offline');
        this.isLoading.set(false);
        this.shouldScroll = true;
      },
    });
  }
}
