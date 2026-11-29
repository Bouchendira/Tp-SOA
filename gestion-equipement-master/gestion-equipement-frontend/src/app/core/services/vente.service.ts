import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { LigneVente, ModePaiement, Vente } from '../models/vente.model';

export interface CreateVenteLigneInput {
  equipementId: string;
  equipementNom: string;
  quantite: number;
  prixUnitaireHT: number;
  tauxTVA: number;
}

export interface CreateVenteInput {
  clientId: string;
  modePaiement: ModePaiement;
  fraisTransport?: number;
  lignes: CreateVenteLigneInput[];
}

@Injectable({ providedIn: 'root' })
export class VenteService extends ApiCrudService<Vente> {
  constructor(http: HttpClient) {
    super(http, 'ventes');
  }

  createVente(input: CreateVenteInput): Observable<Vente> {
    const body = {
      clientId: input.clientId,
      modePaiement: input.modePaiement,
      fraisTransport: input.fraisTransport,
      lignes: input.lignes.map((ligne) => ({
        equipementId: ligne.equipementId,
        quantite: ligne.quantite,
      })),
    };
    return this.create(body);
  }

  annulerVente(id: string): Observable<Vente> {
    return this.http
      .post<Vente>(`${this.url}/${id}/annuler`, {})
      .pipe(tap((vente) => this.replace(vente)));
  }
}
