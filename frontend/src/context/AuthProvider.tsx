import { useCallback, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { userApi } from "../api/endpoints";
import { ApiError } from "../api/client";
import { AuthContext } from "./auth";
import type { AuthState } from "./auth";
import type { UserDto } from "../types";
import { errorMessage } from "../lib/format";

export default function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<UserDto | null>(null);
  const [status, setStatus] = useState<AuthState["status"]>(
    localStorage.getItem("token") ? "loading" : "anonymous",
  );
  const [error, setError] = useState("");
  const signOut = useCallback(() => {
    localStorage.removeItem("token");
    localStorage.removeItem("role");
    setUser(null);
    setStatus("anonymous");
    setError("");
  }, []);
  const refresh = useCallback(async () => {
    const token = localStorage.getItem("token");
    if (!token) return;
    try {
      const profile = await userApi.me();
      if (localStorage.getItem("token") !== token) return;
      setUser(profile);
      localStorage.setItem("role", profile.role);
      setStatus("authenticated");
      setError("");
    } catch (error) {
      if (localStorage.getItem("token") !== token) return;
      if (error instanceof ApiError && error.status === 401) signOut();
      else {
        setError(errorMessage(error));
        setStatus("error");
      }
    }
  }, [signOut]);
  useEffect(() => {
    let active = true;
    void Promise.resolve().then(() => {
      if (active) return refresh();
    });
    window.addEventListener("auth:expired", signOut);
    window.addEventListener("focus", refresh);
    return () => {
      active = false;
      window.removeEventListener("auth:expired", signOut);
      window.removeEventListener("focus", refresh);
    };
  }, [refresh, signOut]);
  async function signIn(token: string) {
    localStorage.setItem("token", token);
    try {
      const profile = await userApi.me();
      setUser(profile);
      localStorage.setItem("role", profile.role);
      setStatus("authenticated");
      setError("");
      return profile;
    } catch (error) {
      signOut();
      throw error;
    }
  }
  return (
    <AuthContext.Provider
      value={{ user, status, error, signIn, signOut, refresh }}
    >
      {children}
    </AuthContext.Provider>
  );
}
