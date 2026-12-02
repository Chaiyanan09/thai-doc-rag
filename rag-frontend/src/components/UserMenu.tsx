"use client";

import { useEffect, useEffectEvent, useRef, useState } from "react";
import { useAuth } from "./AuthProvider";

/** รูปโปรไฟล์ + เมนู (อีเมล โควตาคำถาม ออกจากระบบ) มุมขวาบน แสดงเฉพาะตอน login แล้ว */
export default function UserMenu() {
  const { state, logout } = useAuth();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const close = useEffectEvent(() => setOpen(false));

  useEffect(() => {
    if (!open) return;
    const onPointer = (e: PointerEvent) => {
      if (!ref.current?.contains(e.target as Node)) close();
    };
    const onKey = (e: KeyboardEvent) => e.key === "Escape" && close();
    document.addEventListener("pointerdown", onPointer);
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("pointerdown", onPointer);
      document.removeEventListener("keydown", onKey);
    };
  }, [open]);

  if (state.status !== "signed-in") return null;
  const { me } = state;
  const left = me.dailyLimit > 0 ? Math.max(0, me.dailyLimit - me.questionsToday) : null;

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen(!open)}
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={`บัญชี ${me.email}`}
        className="flex items-center rounded-full ring-zinc-300 hover:ring-2"
      >
        <Avatar name={me.name} picture={me.picture} />
      </button>
      {open && (
        <div
          role="menu"
          className="absolute right-0 top-full z-30 mt-2 w-64 overflow-hidden rounded-2xl border border-zinc-200 bg-white text-sm shadow-lg"
        >
          <div className="border-b border-zinc-100 px-4 py-3">
            <p className="truncate font-medium text-zinc-900">{me.name}</p>
            <p className="truncate text-xs text-zinc-500">{me.email}</p>
          </div>
          {left !== null && (
            <p className="border-b border-zinc-100 px-4 py-3 text-xs text-zinc-500">
              ถามได้อีก <span className="font-medium text-zinc-800">{left}</span> จาก {me.dailyLimit} คำถามใน 24 ชั่วโมง
            </p>
          )}
          <button
            type="button"
            role="menuitem"
            disabled={busy}
            onClick={async () => {
              setBusy(true);
              await logout().finally(() => setBusy(false));
            }}
            className="w-full px-4 py-3 text-left text-zinc-700 hover:bg-zinc-50 disabled:opacity-50"
          >
            ออกจากระบบ
          </button>
        </div>
      )}
    </div>
  );
}

function Avatar({ name, picture }: { name: string; picture: string | null }) {
  const [broken, setBroken] = useState(false);
  if (picture && !broken) {
    return (
      // รูปจาก Google เป็น URL ภายนอกขนาดเล็ก ไม่ต้องผ่าน next/image
      // eslint-disable-next-line @next/next/no-img-element
      <img
        src={picture}
        alt=""
        referrerPolicy="no-referrer"
        onError={() => setBroken(true)}
        className="h-8 w-8 rounded-full object-cover"
      />
    );
  }
  return (
    <span className="flex h-8 w-8 items-center justify-center rounded-full bg-zinc-900 text-xs font-medium text-white">
      {name.trim().charAt(0).toUpperCase() || "?"}
    </span>
  );
}
