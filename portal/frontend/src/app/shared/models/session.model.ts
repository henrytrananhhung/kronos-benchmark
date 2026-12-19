/** Who is signed in. Locally there is no login: the one person on the computer is `local`. */
export interface Session {
  email: string;
  admin: boolean;
  mode: 'LOCAL' | 'IAP';
}
