import { Injectable } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ApiCrudService } from './api-crud.service';
import { Client } from '../models/client.model';

@Injectable({ providedIn: 'root' })
export class ClientService extends ApiCrudService<Client> {
  constructor(http: HttpClient) {
    super(http, 'clients');
  }

  createClient(data: Omit<Client, 'id'>): Observable<Client> {
    return this.create(data);
  }

  updateClient(id: string, data: Omit<Client, 'id'>): Observable<Client> {
    return this.update(id, data);
  }

  deleteClient(id: string): Observable<void> {
    return this.delete(id);
  }
}
