import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { Employe } from '../models/employe.model';

export interface EmployeRequest {
  nom: string;
  cin: string;
  email: string;
  telephone?: string;
  role: Employe['role'];
  motDePasse: string;
}

export interface EmployeUpdateRequest extends Omit<EmployeRequest, 'motDePasse'> {
  motDePasse?: string;
}

@Injectable({ providedIn: 'root' })
export class EmployeService extends ApiCrudService<Employe> {
  constructor(http: HttpClient) {
    super(http, 'employes');
  }

  createEmploye(data: EmployeRequest): Observable<Employe> {
    return this.create(data);
  }

  updateEmploye(id: string, data: EmployeUpdateRequest): Observable<Employe> {
    return this.update(id, data);
  }

  deleteEmploye(id: string): Observable<void> {
    return this.delete(id);
  }
}
