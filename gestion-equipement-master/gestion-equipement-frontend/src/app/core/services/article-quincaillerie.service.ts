import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { ArticleQuincaillerie } from '../models/equipement.model';

export type ArticleQuincaillerieRequest = Omit<ArticleQuincaillerie, 'id' | 'etat' | 'categorieNom'>;

@Injectable({ providedIn: 'root' })
export class ArticleQuincaillerieService extends ApiCrudService<ArticleQuincaillerie> {
  constructor(http: HttpClient) {
    super(http, 'articles-quincaillerie');
  }

  createArticle(data: ArticleQuincaillerieRequest): Observable<ArticleQuincaillerie> {
    return this.create(data);
  }

  loadLowStock(): Observable<ArticleQuincaillerie[]> {
    return this.loadFrom(`${this.url}/low-stock`);
  }

  updateArticle(id: string, data: ArticleQuincaillerieRequest): Observable<ArticleQuincaillerie> {
    return this.update(id, data);
  }

  deleteArticle(id: string): Observable<void> {
    return this.delete(id);
  }
}
