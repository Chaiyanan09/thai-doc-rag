// เรียก Spring Boot (rag-backend) ทั้งหมดผ่านไฟล์นี้
// ใช้ path แบบ relative (/api/...) แล้วให้ Next.js ส่งต่อไป backend (ดู rewrites ใน next.config.ts)
// เบราว์เซอร์จึงคุยกับ origin เดียว session cookie ของการ login ใช้ได้โดยไม่ต้องตั้ง CORS

export type DocumentStatus = "PROCESSING" | "READY" | "FAILED";

export interface DocumentItem {
  id: string;
  filename: string;
  status: DocumentStatus;
  pageCount: number;
  chunkCount: number;
  emptyPages: number[];
  errorMessage: string | null;
  createdAt: string;
  shared: boolean; // เอกสารกลาง (ไฟล์ตัวอย่าง) ทุกคนเห็น ลบจากหน้าเว็บไม่ได้
}

export interface ChatSource {
  n: number; // เลขอ้างอิง [n] ในคำตอบ
  chunkId: number;
  documentId: string;
  filename: string;
  page: number;
  content: string;
  score: number;
  cited: boolean; // คำตอบอ้างถึงชิ้นนี้หรือไม่
}

export interface ChatReply {
  question: string;
  answer: string;
  found: boolean; // false = เอกสารไม่มีคำตอบ
  sources: ChatSource[];
  model: string;
  retrievalMs: number;
  llmMs: number;
  citationFixes: number; // จำนวนประโยคที่ระบบตรวจแล้วแก้เลขอ้างอิงให้
}

export interface Health {
  status: string;
  database: string;
  modelService: string;
}

export interface Me {
  id: string;
  email: string;
  name: string;
  picture: string | null;
  dailyLimit: number; // 0 = ไม่จำกัด
  questionsToday: number; // คำถามใน 24 ชั่วโมงที่ผ่านมา
}

/** ยังไม่ได้ login หรือ session หมดอายุ */
export class UnauthorizedError extends Error {
  constructor() {
    super("กรุณาเข้าสู่ระบบอีกครั้ง");
  }
}

/** AuthProvider ฟัง event นี้แล้วพากลับไปหน้า login เมื่อ API ตอบ 401 */
export const UNAUTHORIZED_EVENT = "thaidocrag:unauthorized";

/** URL ที่พาไปหน้า login ของ Google (backend จัดการ OAuth แล้วพากลับมาที่ "/") */
export const GOOGLE_LOGIN_URL = "/oauth2/authorization/google";

function csrfToken(): string | null {
  const match = document.cookie.match(/(?:^|;\s*)XSRF-TOKEN=([^;]*)/);
  return match ? decodeURIComponent(match[1]) : null;
}

async function send(path: string, init: RequestInit): Promise<Response> {
  const method = (init.method ?? "GET").toUpperCase();
  const headers = new Headers(init.headers);
  if (method !== "GET" && method !== "HEAD") {
    // backend ใช้ cookie จำผู้ใช้ จึงต้องส่ง token กัน CSRF ทุกคำขอที่แก้ข้อมูล
    const token = csrfToken();
    if (token) headers.set("X-XSRF-TOKEN", token);
  }
  return fetch(path, { cache: "no-store", credentials: "same-origin", ...init, headers });
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  let res: Response;
  try {
    res = await send(path, init);
    // token CSRF อาจหายไป (เช่นหลัง login ใหม่) ขอใหม่จาก /api/auth/me แล้วลองอีกครั้ง
    if (res.status === 403 && (init.method ?? "GET") !== "GET") {
      await send("/api/auth/me", {});
      res = await send(path, init);
    }
  } catch {
    throw new Error("ติดต่อหน้าเว็บไม่ได้ ลองรีเฟรชหน้า");
  }
  if (res.status === 401) {
    window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    throw new UnauthorizedError();
  }
  if (!res.ok) {
    const body = (await res.json().catch(() => null)) as { message?: string; error?: string } | null;
    if (body?.message ?? body?.error) throw new Error(body?.message ?? body?.error);
    if (res.status >= 500) throw new Error("ติดต่อ backend ไม่ได้ เปิด Spring Boot แล้วหรือยัง");
    if (res.status === 403) throw new Error("ไม่มีสิทธิ์ทำรายการนี้ ลองรีเฟรชหน้า");
    throw new Error(`HTTP ${res.status}`);
  }
  if (res.status === 204) {
    return undefined as T;
  }
  return (await res.json()) as T;
}

export const api = {
  health: () => request<Health>("/api/health"),

  me: () => request<Me>("/api/auth/me"),

  logout: () => request<void>("/api/auth/logout", { method: "POST" }),

  listDocuments: () => request<DocumentItem[]>("/api/documents"),

  uploadDocument: (file: File) => {
    const form = new FormData();
    form.append("file", file);
    return request<DocumentItem>("/api/documents", { method: "POST", body: form });
  },

  deleteDocument: (id: string) => request<void>(`/api/documents/${id}`, { method: "DELETE" }),

  // documentIds = ไฟล์ที่แนบในแชทนี้ ถ้าไม่ส่ง backend จะค้นจากทุกเอกสารที่ผู้ใช้เห็นได้
  chat: (question: string, documentIds: string[] = []) =>
    request<ChatReply>("/api/chat", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(documentIds.length > 0 ? { question, documentIds } : { question }),
    }),
};
