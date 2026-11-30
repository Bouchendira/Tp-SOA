import { Component } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterLink, RouterLinkActive, Router } from '@angular/router';
import { AuthService } from '../../../core/services/auth.service';
import { RoleEmploye } from '../../../core/models/employe.model';

@Component({
  selector: 'app-navbar',
  standalone: true,
  imports: [CommonModule, RouterLink, RouterLinkActive],
  template: `
    <aside class="sidebar">
      <div class="brand">
        <span class="brand-mark">QM</span>
        <div>
          <div class="brand-name">Quincaillerie</div>
          <div class="brand-sub">&amp; Machinerie</div>
        </div>
      </div>

      <nav>
        <a routerLink="/dashboard" routerLinkActive="active" class="nav-link">Tableau de bord</a>
        <div class="nav-group">Inventaire</div>
        <a routerLink="/categories" routerLinkActive="active" class="nav-link">Categories</a>
        <a routerLink="/machines" routerLinkActive="active" class="nav-link">Materiel informatique</a>
        <a routerLink="/articles" routerLinkActive="active" class="nav-link">Fournitures et accessoires</a>
        <div class="nav-group">Achats et comptabilite</div>
        <a routerLink="/ventes" routerLinkActive="active" class="nav-link">Suivi des achats</a>
        <a routerLink="/clients" routerLinkActive="active" class="nav-link">Fournisseurs</a>
        <div class="nav-group">Gestion du stock</div>
        <a routerLink="/locations" routerLinkActive="active" class="nav-link">Locations fournisseurs</a>
        @if (isAdmin() || canViewAudit()) {
          <div class="nav-group">Administration</div>
          @if (isAdmin()) {
            <a routerLink="/employes" routerLinkActive="active" class="nav-link">Employes</a>
          }
          @if (canViewAudit()) {
            <a routerLink="/audit-logs" routerLinkActive="active" class="nav-link">Journal d'audit</a>
          }
        }
      </nav>

      <div class="sidebar-footer">
        <div class="user-chip">
          <div class="user-avatar">{{ initials() }}</div>
          <div>
            <div class="user-name">{{ auth.user()?.nom }}</div>
            <div class="user-role">{{ auth.user()?.role }}</div>
          </div>
        </div>
        <button class="btn btn-sm logout-btn" (click)="logout()">Deconnexion</button>
      </div>
    </aside>
  `,
  styles: [`
    .sidebar {
      position: fixed;
      top: 0; left: 0; bottom: 0;
      width: var(--sidebar-w);
      background: var(--sidebar);
      color: #fff;
      display: flex;
      flex-direction: column;
      padding: 20px 0;
    }
    .brand {
      display: flex; align-items: center; gap: 10px;
      padding: 0 20px 20px;
      border-bottom: 1px solid rgba(255,255,255,0.1);
      margin-bottom: 12px;
    }
    .brand-mark {
      background: var(--accent);
      color: #fff;
      font-family: var(--font-display);
      font-weight: 700;
      font-size: 15px;
      width: 34px; height: 34px;
      display: flex; align-items: center; justify-content: center;
      border-radius: 4px;
    }
    .brand-name {
      font-family: var(--font-display);
      text-transform: uppercase;
      font-size: 15px;
      line-height: 1.1;
      letter-spacing: 0.02em;
    }
    .brand-sub { font-size: 11px; color: rgba(255,255,255,0.5); }
    nav { display: flex; flex-direction: column; padding: 0 12px; flex: 1; }
    .nav-group {
      font-family: var(--font-mono);
      font-size: 10.5px;
      letter-spacing: 0.08em;
      text-transform: uppercase;
      color: rgba(255,255,255,0.35);
      padding: 16px 10px 6px;
    }
    .nav-link {
      color: rgba(255,255,255,0.8);
      padding: 9px 10px;
      border-radius: var(--radius);
      font-size: 13.5px;
      font-weight: 500;
    }
    .nav-link:hover { background: rgba(255,255,255,0.06); text-decoration: none; }
    .nav-link.active { background: var(--accent); color: #fff; }
    .sidebar-footer {
      padding: 14px 16px 0;
      border-top: 1px solid rgba(255,255,255,0.1);
      margin-top: 12px;
    }
    .user-chip { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; }
    .user-avatar {
      width: 32px; height: 32px; border-radius: 50%;
      background: rgba(255,255,255,0.12);
      display: flex; align-items: center; justify-content: center;
      font-family: var(--font-mono); font-size: 12px; font-weight: 600;
    }
    .user-name { font-size: 13px; font-weight: 600; }
    .user-role {
      font-family: var(--font-mono); font-size: 10.5px;
      color: rgba(255,255,255,0.5); text-transform: uppercase;
    }
    .logout-btn {
      width: 100%;
      background: transparent;
      border-color: rgba(255,255,255,0.2);
      color: rgba(255,255,255,0.85);
    }
    .logout-btn:hover { background: rgba(255,255,255,0.08); }
    @media (max-width: 760px) {
      .sidebar {
        right: 0;
        bottom: auto;
        width: auto;
        height: 108px;
        padding: 8px 10px;
      }
      .brand { padding: 0 6px 6px; margin: 0; border: 0; }
      .brand-mark { width: 30px; height: 30px; }
      nav { flex-direction: row; align-items: center; overflow-x: auto; padding: 0; }
      .nav-group { display: none; }
      .nav-link { flex: 0 0 auto; padding: 8px; font-size: 12px; }
      .sidebar-footer {
        position: absolute;
        top: 8px;
        right: 10px;
        margin: 0;
        padding: 0;
        border: 0;
      }
      .user-chip { display: none; }
      .logout-btn { width: auto; }
    }
  `]
})
export class NavbarComponent {
  constructor(public auth: AuthService, private router: Router) {}

  isAdmin(): boolean {
    return this.auth.hasRole(RoleEmploye.ADMINISTRATEUR);
  }

  canViewAudit(): boolean {
    return this.auth.hasRole(RoleEmploye.ADMINISTRATEUR, RoleEmploye.COMPTABLE);
  }

  initials(): string {
    const nom = this.auth.user()?.nom ?? '';
    return nom
      .split(' ')
      .map((p) => p[0])
      .join('')
      .slice(0, 2)
      .toUpperCase();
  }

  logout(): void {
    this.auth.logout();
    this.router.navigateByUrl('/login');
  }
}
