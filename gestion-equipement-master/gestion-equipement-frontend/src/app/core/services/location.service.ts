import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { Location } from '../models/location.model';

export interface CreateLocationInput {
  clientId: string;
  machineId: string;
  dateDebut: string;
  dateFinPrevue: string;
  caution?: number;
  fraisTransport?: number;
  modeLivraison?: Location['modeLivraison'];
}

@Injectable({ providedIn: 'root' })
export class LocationService extends ApiCrudService<Location> {
  constructor(http: HttpClient) {
    super(http, 'locations');
  }

  createLocation(input: CreateLocationInput): Observable<Location> {
    return this.create(input);
  }

  terminerLocation(id: string): Observable<Location> {
    return this.http
      .post<Location>(`${this.url}/${id}/retour`, {})
      .pipe(tap((location) => this.replace(location)));
  }

  annulerLocation(id: string): Observable<Location> {
    return this.http
      .post<Location>(`${this.url}/${id}/annuler`, {})
      .pipe(tap((location) => this.replace(location)));
  }
}
