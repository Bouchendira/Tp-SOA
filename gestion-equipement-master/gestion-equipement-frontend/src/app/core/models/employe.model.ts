export enum RoleEmploye {
  ADMINISTRATEUR = 'ADMINISTRATEUR',
  MAGASINIER = 'MAGASINIER',
  AGENT = 'AGENT',
  COMPTABLE = 'COMPTABLE',
  LECTURE_SEULE = 'LECTURE_SEULE',
}

export interface Employe {
  id: string;
  nom: string;
  cin: string;
  email: string;
  telephone?: string;
  role: RoleEmploye;
}
