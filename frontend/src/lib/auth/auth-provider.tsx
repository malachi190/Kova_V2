"use client";

import { createContext, use, useEffect, useState, type ReactNode } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { type Session, getSession, refreshSession, setSession, subscribe } from "./token-store";

type AuthState = {
  /** null = signed out, undefined = still checking the refresh cookie */
  session: Session | null | undefined;
  signIn: (session: Session) => void;
  signOut: () => Promise<void>;
};

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setState] = useState<Session | null | undefined>(() => getSession() ?? undefined);
  const queryClient = useQueryClient();

  useEffect(() => {
    const unsubscribe = subscribe(setState);
    // On page load, restore the session from the httpOnly cookie.
    if (getSession() === null) {
      void refreshSession();
    }
    return () => {
      unsubscribe();
    };
  }, []);

  const value: AuthState = {
    session,
    signIn: (s) => setSession(s),
    signOut: async () => {
      await fetch("/api/auth/logout", { method: "POST" });
      setSession(null);
      queryClient.clear();
    },
  };
  return <AuthContext value={value}>{children}</AuthContext>;
}

export function useAuth() {
  const ctx = use(AuthContext);
  if (!ctx) throw new Error("useAuth must be used inside <AuthProvider>");
  return ctx;
}
