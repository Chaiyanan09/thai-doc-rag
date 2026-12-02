"use client";

import { GOOGLE_LOGIN_URL } from "@/lib/api";
import { useAuth } from "./AuthProvider";
import { Spinner } from "./icons";

/** แสดงเนื้อหาเมื่อ login แล้ว ไม่อย่างนั้นแสดงหน้าเข้าสู่ระบบ */
export default function AuthGate({ children }: { children: React.ReactNode }) {
  const { state, retry } = useAuth();

  if (state.status === "signed-in") {
    return children;
  }

  if (state.status === "loading") {
    return (
      <div className="flex flex-1 items-center justify-center text-zinc-400">
        <Spinner className="h-6 w-6" />
      </div>
    );
  }

  if (state.status === "error") {
    return (
      <Card title="ติดต่อระบบไม่ได้" text={state.message}>
        <button
          type="button"
          onClick={retry}
          className="mt-6 w-full rounded-xl border border-zinc-300 bg-white px-4 py-2.5 text-sm font-medium hover:bg-zinc-50"
        >
          ลองอีกครั้ง
        </button>
      </Card>
    );
  }

  return (
    <Card
      title="เข้าสู่ระบบเพื่อใช้งาน"
      text="ถามตอบจากเอกสาร PDF ภาษาไทย พร้อมบอกว่าคำตอบมาจากไฟล์ไหน หน้าไหน ไฟล์ที่คุณแนบจะเห็นได้เฉพาะคุณ"
    >
      {state.loginError && (
        <p role="alert" className="mt-5 rounded-xl bg-rose-50 px-4 py-3 text-sm text-rose-800">
          {state.loginError}
        </p>
      )}
      {/* ลิงก์ธรรมดา ไม่ใช่ next/link เพราะเป็น route ของ backend ที่พาไป Google */}
      <a
        href={GOOGLE_LOGIN_URL}
        className="mt-6 flex w-full items-center justify-center gap-2 rounded-xl bg-zinc-900 px-4 py-3 text-sm font-medium text-white hover:bg-zinc-700"
      >
        เข้าสู่ระบบด้วย Google
      </a>
      <p className="mt-4 text-center text-xs text-zinc-400">ใช้ชื่อ อีเมล และรูปโปรไฟล์จากบัญชี Google เท่านั้น</p>
    </Card>
  );
}

function Card({ title, text, children }: { title: string; text: string; children: React.ReactNode }) {
  return (
    <div className="flex flex-1 items-start justify-center px-6 pt-20">
      <div className="w-full max-w-sm rounded-2xl border border-zinc-200 bg-white p-8 shadow-sm">
        <h1 className="text-xl font-semibold tracking-tight">{title}</h1>
        <p className="mt-2 text-sm leading-relaxed text-zinc-500">{text}</p>
        {children}
      </div>
    </div>
  );
}
