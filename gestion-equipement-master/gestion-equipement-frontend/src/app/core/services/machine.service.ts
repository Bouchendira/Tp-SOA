import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { Machine } from '../models/equipement.model';

export type MachineRequest = Omit<Machine, 'id' | 'etat' | 'categorieNom'>;

@Injectable({ providedIn: 'root' })
export class MachineService extends ApiCrudService<Machine> {
  constructor(http: HttpClient) {
    super(http, 'machines');
  }

  createMachine(data: MachineRequest): Observable<Machine> {
    return this.create(data);
  }

  updateMachine(id: string, data: MachineRequest): Observable<Machine> {
    return this.update(id, data);
  }

  setEnMaintenance(id: string): Observable<Machine> {
    return this.http
      .post<Machine>(`${this.url}/${id}/maintenance`, {})
      .pipe(tap((machine) => this.replace(machine)));
  }

  setDisponible(id: string): Observable<Machine> {
    return this.http
      .post<Machine>(`${this.url}/${id}/fin-maintenance`, {})
      .pipe(tap((machine) => this.replace(machine)));
  }

  deleteMachine(id: string): Observable<void> {
    return this.delete(id);
  }
}
