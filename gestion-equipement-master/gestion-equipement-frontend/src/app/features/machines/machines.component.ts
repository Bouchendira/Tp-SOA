import { Component, OnInit, computed, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import { MachineService } from '../../core/services/machine.service';
import { CategorieService } from '../../core/services/categorie.service';
import { Machine, MachineDisponibilite } from '../../core/models/equipement.model';
import { Categorie } from '../../core/models/categorie.model';
import { SearchBarComponent } from '../../shared/components/search-bar/search-bar.component';
import { BadgeComponent } from '../../shared/components/badge/badge.component';
import { AuthService } from '../../core/services/auth.service';
import { RoleEmploye } from '../../core/models/employe.model';
import { getApiErrorMessage } from '../../core/services/api-error';

interface MachineForm {
  nom: string;
  description: string;
  marque: string;
  modele: string;
  prixVenteHT: number | null;
  tauxTVA: number | null;
  categorieId: string;
  numeroSerie: string;
  prixLocationJourHT: number | null;
  dateAcquisition: string;
  intervalleMaintenanceJours: number | null;
  caution: number | null;
}

const EMPTY_FORM: MachineForm = {
  nom: '', description: '', marque: '', modele: '',
  prixVenteHT: null, tauxTVA: 19, categorieId: '',
  numeroSerie: '', prixLocationJourHT: null, dateAcquisition: '',
  intervalleMaintenanceJours: null, caution: null,
};

@Component({
  selector: 'app-machines',
  standalone: true,
  imports: [CommonModule, FormsModule, SearchBarComponent, BadgeComponent],
  template: `
    <header class="page-header">
      <div>
        <span class="eyebrow">Inventaire</span>
        <h1>Materiel informatique</h1>
      </div>
      @if (canManage()) {
        <button class="btn btn-primary" (click)="openCreate()">+ Nouvel equipement</button>
      }
    </header>

    @if (success()) { <p class="text-muted" role="status">{{ success() }}</p> }

    <div class="flex-between" style="margin-bottom:14px; flex-wrap:wrap; gap:10px">
      <app-search-bar [(value)]="search" placeholder="Rechercher par nom, marque, N/S..."></app-search-bar>
      <div class="flex gap-8" style="align-items:center; flex-wrap:wrap; justify-content:flex-end">
        <input id="availabilityStart" type="date" [(ngModel)]="availabilityStart" aria-label="Debut de disponibilite" />
        <input id="availabilityEnd" type="date" [(ngModel)]="availabilityEnd" aria-label="Fin de disponibilite" />
        <button class="btn btn-sm btn-primary" (click)="searchAvailability()" [disabled]="loading()">Verifier dates</button>
        @if (availabilityFilterActive()) {
          <button class="btn btn-sm" (click)="clearAvailability()" [disabled]="loading()">Tout voir</button>
        }
        <span class="text-muted" style="font-size:12.5px">{{ filtered().length }} resultat(s)</span>
      </div>
    </div>

    <div class="table-wrap">
      @if (loading()) {
        <p class="text-muted" style="padding:20px">Chargement du materiel informatique...</p>
      } @else if (pageError()) {
        <p class="hint" role="alert" style="padding:20px">{{ pageError() }}</p>
      } @else if (filtered().length === 0) {
        <div class="empty-state">
          <h3>Aucun equipement informatique</h3>
          <p>Essayez un autre terme de recherche ou ajoutez-en une nouvelle.</p>
        </div>
      } @else {
        <table>
          <thead>
            <tr>
              <th>Equipement</th><th>Categorie</th><th>N/S</th>
              <th>Prix location/j</th><th>Etat</th><th>Disponibilite</th><th></th>
            </tr>
          </thead>
          <tbody>
            @for (m of filtered(); track m.id) {
              <tr>
                <td>
                  <strong>{{ m.nom }}</strong>
                  <div class="text-muted" style="font-size:12px">{{ m.marque }} {{ m.modele }}</div>
                </td>
                <td>{{ m.categorieNom }}</td>
                <td class="mono">{{ m.numeroSerie }}</td>
                <td class="num">{{ m.prixLocationJourHT | number:'1.2-2' }} DT</td>
                <td><app-badge [value]="m.etat"></app-badge></td>
                <td>
                  @if (availabilityResults()[m.id]; as availability) {
                    <app-badge [value]="availability.disponible ? 'DISPONIBLE' : 'INDISPONIBLE'"></app-badge>
                    @if (availability.raison) {
                      <div class="text-muted" style="font-size:12px">{{ availability.raison }}</div>
                    }
                  } @else {
                    <span class="text-muted">-</span>
                  }
                  @if (availabilityStart && availabilityEnd) {
                    <button class="btn btn-sm" (click)="checkMachineAvailability(m)" [disabled]="checkingAvailability() === m.id">
                      {{ checkingAvailability() === m.id ? 'Verification...' : 'Verifier' }}
                    </button>
                  }
                </td>
                <td class="row-actions">
                  @if (canManage()) {
                    @if (m.etat === 'EN_MAINTENANCE') {
                      <button class="btn btn-sm" (click)="setDisponible(m)">Fin maintenance</button>
                    } @else if (m.etat === 'DISPONIBLE') {
                      <button class="btn btn-sm" (click)="setMaintenance(m)">Maintenance</button>
                    }
                    <button class="btn btn-sm" (click)="openEdit(m)">Modifier</button>
                    <button class="btn btn-sm btn-danger" (click)="remove(m)">Supprimer</button>
                  }
                </td>
              </tr>
            }
          </tbody>
        </table>
      }
    </div>

    @if (modalOpen()) {
      <div class="modal-backdrop" (click)="closeModal()">
        <div class="modal" (click)="$event.stopPropagation()" style="max-width:640px">
          <div class="modal-header">
            <h3 class="mt-0">{{ editing() ? "Modifier l'equipement informatique" : 'Nouvel equipement informatique' }}</h3>
            <button class="modal-close" (click)="closeModal()">&times;</button>
          </div>
          <div class="modal-body">
            <div class="form-grid">
              <div class="field">
                <label>Nom</label>
                <input [(ngModel)]="form.nom" name="nom" />
              </div>
              <div class="field">
                <label>Categorie</label>
                <select [(ngModel)]="form.categorieId" name="categorieId">
                  <option value="" disabled>Choisir...</option>
                  @for (c of categories(); track c.id) {
                    <option [value]="c.id">{{ c.nom }}</option>
                  }
                </select>
              </div>
              <div class="field">
                <label>Marque</label>
                <input [(ngModel)]="form.marque" name="marque" />
              </div>
              <div class="field">
                <label>Modele</label>
                <input [(ngModel)]="form.modele" name="modele" />
              </div>
              <div class="field">
                <label>Numero de serie</label>
                <input [(ngModel)]="form.numeroSerie" name="numeroSerie" />
              </div>
              <div class="field">
                <label>Date d'acquisition</label>
                <input type="date" [(ngModel)]="form.dateAcquisition" name="dateAcquisition" />
              </div>
              <div class="field">
                <label>Prix de vente HT</label>
                <input type="number" [(ngModel)]="form.prixVenteHT" name="prixVenteHT" />
              </div>
              <div class="field">
                <label>Taux TVA (%)</label>
                <input type="number" [(ngModel)]="form.tauxTVA" name="tauxTVA" />
              </div>
              <div class="field">
                <label>Prix location / jour HT</label>
                <input type="number" [(ngModel)]="form.prixLocationJourHT" name="prixLocationJourHT" />
              </div>
              <div class="field">
                <label>Caution</label>
                <input type="number" [(ngModel)]="form.caution" name="caution" />
              </div>
              <div class="field">
                <label>Intervalle maintenance (jours)</label>
                <input type="number" [(ngModel)]="form.intervalleMaintenanceJours" name="intervalleMaintenanceJours" />
              </div>
            </div>
            <div class="field">
              <label>Description</label>
              <textarea [(ngModel)]="form.description" name="description" rows="2"></textarea>
            </div>
            @if (error()) { <p class="hint">{{ error() }}</p> }
            <div class="form-actions">
              <button class="btn" (click)="closeModal()">Annuler</button>
              <button class="btn btn-primary" (click)="save()">Enregistrer</button>
            </div>
          </div>
        </div>
      </div>
    }
  `,
})
export class MachinesComponent implements OnInit {
  search = '';
  machines = signal<Machine[]>([]);
  categories = signal<Categorie[]>([]);
  modalOpen = signal(false);
  loading = signal(true);
  pageError = signal<string | null>(null);
  success = signal<string | null>(null);
  availabilityResults = signal<Record<string, MachineDisponibilite>>({});
  availabilityFilterActive = signal(false);
  checkingAvailability = signal<string | null>(null);
  availabilityStart = '';
  availabilityEnd = '';
  editing = signal<Machine | null>(null);
  error = signal<string | null>(null);
  form: MachineForm = { ...EMPTY_FORM };

  filtered = computed(() => {
    const term = this.search.trim().toLowerCase();
    const list = this.machines();
    if (!term) return list;
    return list.filter(
      (m) =>
        m.nom.toLowerCase().includes(term) ||
        (m.marque ?? '').toLowerCase().includes(term) ||
        (m.numeroSerie ?? '').toLowerCase().includes(term) ||
        (m.categorieNom ?? '').toLowerCase().includes(term)
    );
  });

  constructor(
    private machineService: MachineService,
    private categorieService: CategorieService,
    private auth: AuthService
  ) {}

  canManage(): boolean {
    return this.auth.hasRole(RoleEmploye.ADMINISTRATEUR, RoleEmploye.MAGASINIER);
  }

  ngOnInit(): void {
    this.machineService.data$.subscribe((data) => this.machines.set(data));
    this.categorieService.data$.subscribe((data) => this.categories.set(data));
    forkJoin([this.machineService.load(), this.categorieService.load()]).subscribe({
      next: () => this.loading.set(false),
      error: (error: unknown) => {
        this.loading.set(false);
        this.pageError.set(getApiErrorMessage(error));
      },
    });
  }

  searchAvailability(): void {
    if (!this.availabilityStart || !this.availabilityEnd) {
      this.pageError.set('Les deux dates sont obligatoires pour verifier la disponibilite.');
      return;
    }
    if (this.availabilityEnd < this.availabilityStart) {
      this.pageError.set('La date de fin doit etre posterieure ou egale a la date de debut.');
      return;
    }

    this.loading.set(true);
    this.pageError.set(null);
    this.availabilityResults.set({});
    this.machineService.loadAvailable(this.availabilityStart, this.availabilityEnd).subscribe({
      next: () => {
        this.availabilityFilterActive.set(true);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.loading.set(false);
        this.pageError.set(getApiErrorMessage(error));
      },
    });
  }

  clearAvailability(): void {
    this.availabilityFilterActive.set(false);
    this.availabilityStart = '';
    this.availabilityEnd = '';
    this.availabilityResults.set({});
    this.loading.set(true);
    this.pageError.set(null);
    this.machineService.load().subscribe({
      next: () => this.loading.set(false),
      error: (error: unknown) => {
        this.loading.set(false);
        this.pageError.set(getApiErrorMessage(error));
      },
    });
  }

  checkMachineAvailability(machine: Machine): void {
    if (!this.availabilityStart || !this.availabilityEnd) {
      return;
    }
    this.pageError.set(null);
    this.checkingAvailability.set(machine.id);
    this.machineService.checkAvailability(machine.id, this.availabilityStart, this.availabilityEnd).subscribe({
      next: (result) => {
        this.availabilityResults.update((results) => ({ ...results, [machine.id]: result }));
        this.checkingAvailability.set(null);
      },
      error: (error: unknown) => {
        this.checkingAvailability.set(null);
        this.pageError.set(getApiErrorMessage(error));
      },
    });
  }

  openCreate(): void {
    this.success.set(null);
    this.editing.set(null);
    this.form = { ...EMPTY_FORM, tauxTVA: 19 };
    this.error.set(null);
    this.modalOpen.set(true);
  }

  openEdit(m: Machine): void {
    this.success.set(null);
    this.editing.set(m);
    this.form = {
      nom: m.nom, description: m.description ?? '', marque: m.marque ?? '', modele: m.modele ?? '',
      prixVenteHT: m.prixVenteHT, tauxTVA: m.tauxTVA, categorieId: m.categorieId,
      numeroSerie: m.numeroSerie ?? '', prixLocationJourHT: m.prixLocationJourHT ?? null,
      dateAcquisition: m.dateAcquisition ?? '', intervalleMaintenanceJours: m.intervalleMaintenanceJours ?? null,
      caution: m.caution ?? null,
    };
    this.error.set(null);
    this.modalOpen.set(true);
  }

  closeModal(): void {
    this.modalOpen.set(false);
  }

  save(): void {
    if (!this.form.nom.trim() || !this.form.categorieId || this.form.prixVenteHT == null) {
      this.error.set('Nom, categorie et prix de vente sont obligatoires');
      return;
    }
    const editing = this.editing();
    const payload = {
      nom: this.form.nom,
      description: this.form.description,
      marque: this.form.marque,
      modele: this.form.modele,
      prixVenteHT: this.form.prixVenteHT!,
      tauxTVA: this.form.tauxTVA ?? 19,
      categorieId: this.form.categorieId,
      numeroSerie: this.form.numeroSerie,
      prixLocationJourHT: this.form.prixLocationJourHT ?? undefined,
      dateAcquisition: this.form.dateAcquisition || undefined,
      intervalleMaintenanceJours: this.form.intervalleMaintenanceJours ?? undefined,
      caution: this.form.caution ?? undefined,
    };

    if (editing) {
      this.machineService.updateMachine(editing.id, payload).subscribe({
        next: () => {
          this.success.set('Machine mise a jour.');
          this.closeModal();
        },
        error: (error: unknown) => this.error.set(getApiErrorMessage(error)),
      });
    } else {
      this.machineService.createMachine(payload).subscribe({
        next: () => {
          this.success.set('Machine creee.');
          this.closeModal();
        },
        error: (error: unknown) => this.error.set(getApiErrorMessage(error)),
      });
    }
  }

  setMaintenance(m: Machine): void {
    this.machineService.setEnMaintenance(m.id).subscribe({
      next: () => this.success.set('Machine passee en maintenance.'),
      error: (error: unknown) => this.pageError.set(getApiErrorMessage(error)),
    });
  }

  setDisponible(m: Machine): void {
    this.machineService.setDisponible(m.id).subscribe({
      next: () => this.success.set('Machine remise en disponibilite.'),
      error: (error: unknown) => this.pageError.set(getApiErrorMessage(error)),
    });
  }

  remove(m: Machine): void {
    if (confirm(`Supprimer la machine "${m.nom}" ?`)) {
      this.machineService.deleteMachine(m.id).subscribe({
        next: () => this.success.set('Machine supprimee.'),
        error: (error: unknown) => this.pageError.set(getApiErrorMessage(error)),
      });
    }
  }
}
