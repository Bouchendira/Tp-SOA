import { Component, OnInit, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { AuditLog, AuditLogSearch } from '../../core/models/audit-log.model';
import { AuditLogService } from '../../core/services/audit-log.service';
import { getApiErrorMessage } from '../../core/services/api-error';
import { BadgeComponent } from '../../shared/components/badge/badge.component';

@Component({
  selector: 'app-audit-logs',
  standalone: true,
  imports: [CommonModule, FormsModule, BadgeComponent],
  template: `
    <header class="page-header">
      <div>
        <span class="eyebrow">Administration</span>
        <h1>Journal d'audit</h1>
      </div>
    </header>

    <form class="card card-pad" (ngSubmit)="search()">
      <div class="form-grid">
        <div class="field">
          <label for="actorEmail">Acteur (email)</label>
          <input id="actorEmail" [(ngModel)]="filters.actorEmail" name="actorEmail" type="search" />
        </div>
        <div class="field">
          <label for="entityType">Type d'entite</label>
          <input id="entityType" [(ngModel)]="filters.entityType" name="entityType" />
        </div>
        <div class="field">
          <label for="action">Action</label>
          <input id="action" [(ngModel)]="filters.action" name="action" />
        </div>
        <div class="field">
          <label for="from">Depuis</label>
          <input id="from" [(ngModel)]="filters.from" name="from" type="datetime-local" />
        </div>
        <div class="field">
          <label for="to">Jusqu'a</label>
          <input id="to" [(ngModel)]="filters.to" name="to" type="datetime-local" />
        </div>
      </div>
      @if (pageError()) { <p class="hint" role="alert">{{ pageError() }}</p> }
      <div class="form-actions">
        <button class="btn" type="button" (click)="clear()">Effacer</button>
        <button class="btn btn-primary" type="submit" [disabled]="loading()">Rechercher</button>
      </div>
    </form>

    <div class="table-wrap" style="margin-top:16px">
      @if (loading()) {
        <p class="text-muted" style="padding:20px">Chargement du journal...</p>
      } @else if (pageError()) {
        <p class="hint" role="alert" style="padding:20px">{{ pageError() }}</p>
      } @else if (logs().length === 0) {
        <div class="empty-state">
          <h3>Aucune entree</h3>
          <p>Aucune action ne correspond aux filtres.</p>
        </div>
      } @else {
        <table>
          <thead>
            <tr>
              <th>Date</th><th>Acteur</th><th>Role</th><th>Action</th>
              <th>Entite</th><th>ID entite</th><th>Details</th>
            </tr>
          </thead>
          <tbody>
            @for (log of logs(); track log.id) {
              <tr>
                <td class="num">{{ log.timestamp | date:'short' }}</td>
                <td>{{ log.actorEmail }}</td>
                <td>{{ log.actorRole }}</td>
                <td><app-badge [value]="log.action"></app-badge></td>
                <td>{{ log.entityType }}</td>
                <td class="mono">{{ log.entityId || '-' }}</td>
                <td>{{ log.details || '-' }}</td>
              </tr>
            }
          </tbody>
        </table>
      }
    </div>
  `,
})
export class AuditLogsComponent implements OnInit {
  logs = signal<AuditLog[]>([]);
  loading = signal(true);
  pageError = signal<string | null>(null);
  filters: AuditLogSearch = {
    actorEmail: '',
    entityType: '',
    action: '',
    from: '',
    to: '',
  };

  constructor(private auditLogService: AuditLogService) {}

  ngOnInit(): void {
    this.auditLogService.data$.subscribe((logs) => this.logs.set(logs));
    this.search();
  }

  search(): void {
    if (this.filters.from && this.filters.to && this.filters.to < this.filters.from) {
      this.pageError.set('La date de fin doit etre posterieure ou egale a la date de debut.');
      return;
    }

    this.loading.set(true);
    this.pageError.set(null);
    this.auditLogService.search(this.filters).subscribe({
      next: () => this.loading.set(false),
      error: (error: unknown) => {
        this.loading.set(false);
        this.pageError.set(getApiErrorMessage(error));
      },
    });
  }

  clear(): void {
    this.filters = { actorEmail: '', entityType: '', action: '', from: '', to: '' };
    this.search();
  }
}
