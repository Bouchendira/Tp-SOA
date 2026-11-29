import { Injectable, PLATFORM_ID, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { isPlatformBrowser } from '@angular/common';
import { Observable, map, tap } from 'rxjs';
import { environment } from '../../../environments/environment';
import { RoleEmploye } from '../models/employe.model';

const USER_STORAGE_KEY = 'gestion-equipement.currentUser';
const TOKEN_STORAGE_KEY = 'gestion-equipement.token';

interface LoginResponse {
  token: string;
  nom: string;
  role: RoleEmploye;
}

export interface AuthenticatedUser {
  nom: string;
  email: string;
  role: RoleEmploye;
}

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly isBrowser = isPlatformBrowser(inject(PLATFORM_ID));
  private readonly http = inject(HttpClient);
  private readonly currentUserSignal = signal<AuthenticatedUser | null>(this.readFromStorage());
  readonly user = this.currentUserSignal.asReadonly();

  currentUser(): AuthenticatedUser | null {
    return this.currentUserSignal();
  }

  token(): string | null {
    return this.isBrowser ? localStorage.getItem(TOKEN_STORAGE_KEY) : null;
  }

  isLoggedIn(): boolean {
    return this.currentUserSignal() !== null && this.token() !== null;
  }

  hasRole(...roles: RoleEmploye[]): boolean {
    const user = this.currentUserSignal();
    return !!user && roles.includes(user.role);
  }

  login(email: string, motDePasse: string): Observable<AuthenticatedUser> {
    return this.http
      .post<LoginResponse>(`${environment.apiUrl}/auth/login`, { email, motDePasse })
      .pipe(
        map((response) => ({
          user: { nom: response.nom, email, role: response.role },
          token: response.token,
        })),
        tap(({ user, token }) => {
          this.currentUserSignal.set(user);
          if (this.isBrowser) {
            localStorage.setItem(USER_STORAGE_KEY, JSON.stringify(user));
            localStorage.setItem(TOKEN_STORAGE_KEY, token);
          }
        }),
        map(({ user }) => user)
      );
  }

  logout(): void {
    this.currentUserSignal.set(null);
    if (this.isBrowser) {
      localStorage.removeItem(USER_STORAGE_KEY);
      localStorage.removeItem(TOKEN_STORAGE_KEY);
    }
  }

  private readFromStorage(): AuthenticatedUser | null {
    if (!this.isBrowser) {
      return null;
    }
    const raw = localStorage.getItem(USER_STORAGE_KEY);
    if (!raw || !localStorage.getItem(TOKEN_STORAGE_KEY)) {
      return null;
    }
    try {
      return JSON.parse(raw) as AuthenticatedUser;
    } catch {
      localStorage.removeItem(USER_STORAGE_KEY);
      localStorage.removeItem(TOKEN_STORAGE_KEY);
      return null;
    }
  }
}
