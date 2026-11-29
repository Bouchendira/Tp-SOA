import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { Categorie } from '../models/categorie.model';

@Injectable({ providedIn: 'root' })
export class CategorieService extends ApiCrudService<Categorie> {
  constructor(http: HttpClient) {
    super(http, 'categories');
  }

  createCategorie(data: Omit<Categorie, 'id'>): Observable<Categorie> {
    return this.create(data);
  }

  updateCategorie(id: string, data: Omit<Categorie, 'id'>): Observable<Categorie> {
    return this.update(id, data);
  }

  deleteCategorie(id: string): Observable<void> {
    return this.delete(id);
  }
}
