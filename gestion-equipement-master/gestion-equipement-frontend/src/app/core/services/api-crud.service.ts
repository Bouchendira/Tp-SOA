import { HttpClient, HttpParams } from '@angular/common/http';
import { BehaviorSubject, Observable, forkJoin, map, of, switchMap, tap } from 'rxjs';
import { environment } from '../../../environments/environment';

interface PageResponse<T> {
  content: T[];
  totalPages: number;
}

export abstract class ApiCrudService<T extends { id: string }> {
  protected dataSubject = new BehaviorSubject<T[]>([]);
  readonly data$ = this.dataSubject.asObservable();
  protected readonly url: string;

  protected constructor(protected http: HttpClient, endpoint: string) {
    this.url = `${environment.apiUrl}/${endpoint}`;
  }

  load(): Observable<T[]> {
    return this.loadFrom(this.url);
  }

  protected loadFrom(endpoint: string, filters = new HttpParams()): Observable<T[]> {
    const params = filters.set('page', 0).set('size', 100);
    return this.http.get<PageResponse<T>>(endpoint, { params }).pipe(
      switchMap((firstPage) => {
        if (firstPage.totalPages <= 1) {
          return of(firstPage.content);
        }

        const remainingPages = Array.from({ length: firstPage.totalPages - 1 }, (_, index) =>
          this.http.get<PageResponse<T>>(endpoint, {
            params: params.set('page', index + 1),
          })
        );
        return forkJoin(remainingPages).pipe(
          map((pages) => [...firstPage.content, ...pages.flatMap((page) => page.content)])
        );
      }),
      tap((items) => this.dataSubject.next(items))
    );
  }

  getAll(): T[] {
    return this.dataSubject.value;
  }

  protected create(body: object): Observable<T> {
    return this.http.post<T>(this.url, body).pipe(
      tap((item) => this.dataSubject.next([...this.dataSubject.value, item]))
    );
  }

  protected update(id: string, body: object): Observable<T> {
    return this.http.put<T>(`${this.url}/${id}`, body).pipe(
      tap((item) => this.replace(item))
    );
  }

  protected delete(id: string): Observable<void> {
    return this.http.delete<void>(`${this.url}/${id}`).pipe(
      tap(() => this.dataSubject.next(this.dataSubject.value.filter((item) => item.id !== id)))
    );
  }

  protected replace(item: T): void {
    const exists = this.dataSubject.value.some((current) => current.id === item.id);
    this.dataSubject.next(
      exists
        ? this.dataSubject.value.map((current) => (current.id === item.id ? item : current))
        : [...this.dataSubject.value, item]
    );
  }
}
