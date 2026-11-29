import { createContext, useContext } from "react";
import type { UserDto } from "../types";

export interface AuthState {
  user: UserDto | null;
  status: "loading" | "authenticated" | "anonymous" | "error";
  error: string;
  signIn: (token: string) => Promise<UserDto>;
  signOut: () => void;
  refresh: () => Promise<void>;
}
export const AuthContext = createContext<AuthState | null>(null);
export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error("AuthProvider is missing");
  return context;
}
