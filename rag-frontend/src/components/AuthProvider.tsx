"use client";

import { createContext, useCallback, useContext, useEffect, useState } from "react";
import { api, UNAUTHORIZED_EVENT, UnauthorizedError, type Me } from "@/lib/api";

type AuthState =
  | { status: "loading" }
  | { status: "signed-out"; loginError: string | null }
  | { status: "error"; message: string }
  | { status: "signed-in"; me: Me };

type AuthContextValue = {
  state: AuthState;
  retry: () => void;
  logout: () => Promise<void>;
  /** นับคำถามเพิ่มหลังถามสำเร็จ (ไม่ต้องเรียก /api/auth/me ทุกครั้ง) */
  countQuestion: () => void;
};

const AuthContext = createContext<AuthContextValue | null>(null);

const LOGIN_ERRORS: Record<string, string> = {
  not_allowed: "บัญชีนี้ไม่ได้รับอนุญาตให้ใช้งาน ติดต่อผู้ดูแลระบบ",
  email_not_verified: "อีเมลของบัญชี Google นี้ยังไม่ได้ยืนยัน",
  access_denied: "ยกเลิกการเข้าสู่ระบบแล้ว",
};

/** อ่าน ?login_error= ที่ backend ส่งกลับมาเมื่อ login ไม่สำเร็จ แล้วลบออกจาก URL */
function takeLoginError(): string | null {
  const url = new URL(window.location.href);
  const code = url.searchParams.get("login_error");
  if (!code) return null;
  url.searchParams.delete("login_error");
  window.history.replaceState(null, "", url.pathname + url.search + url.hash);
  return LOGIN_ERRORS[code] ?? `เข้าสู่ระบบไม่สำเร็จ (${code})`;
}

export function AuthProvider({ children }: { children: React.ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: "loading" });
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    api
      .me()
      .then((me) => !cancelled && setState({ status: "signed-in", me }))
      .catch((e) => {
        if (cancelled) return;
        setState(
          e instanceof UnauthorizedError
            ? { status: "signed-out", loginError: takeLoginError() }
            : { status: "error", message: (e as Error).message },
        );
      });
    return () => {
      cancelled = true;
    };
  }, [attempt]);

  // API ตัวไหนตอบ 401 (session หมดอายุ) ให้กลับไปหน้า login
  useEffect(() => {
    const onUnauthorized = () => setState({ status: "signed-out", loginError: null });
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  }, []);

  const retry = useCallback(() => {
    setState({ status: "loading" });
    setAttempt((n) => n + 1);
  }, []);

  const logout = useCallback(async () => {
    try {
      await api.logout();
    } finally {
      setState({ status: "signed-out", loginError: null });
    }
  }, []);

  const countQuestion = useCallback(() => {
    setState((s) =>
      s.status === "signed-in" ? { ...s, me: { ...s.me, questionsToday: s.me.questionsToday + 1 } } : s,
    );
  }, []);

  return <AuthContext value={{ state, retry, logout, countQuestion }}>{children}</AuthContext>;
}

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) throw new Error("useAuth must be used inside <AuthProvider>");
  return value;
}
