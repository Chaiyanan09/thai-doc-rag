import type { NextConfig } from "next";

// หน้าเว็บส่งต่อคำขอเหล่านี้ไปที่ Spring Boot เบราว์เซอร์จึงเห็นทุกอย่างเป็น origin เดียว
// (session cookie ของการ login ใช้ได้ ไม่ต้องตั้ง CORS) ค่านี้ถูกอ่านตอน `next dev` / `next build`
const backendUrl = (process.env.BACKEND_URL ?? "http://localhost:8081").replace(/\/+$/, "");

const nextConfig: NextConfig = {
  // สร้างโฟลเดอร์ .next/standalone ที่มีแค่ไฟล์ที่ต้องใช้รัน ให้ Docker image เล็ก (ไม่กระทบ npm run dev)
  output: "standalone",
  cacheComponents: true,
  partialPrefetching: true,
  turbopack: {
    rules: {
      "*.css": {
        loaders: ["@tailwindcss/turbopack"],
        as: "*.css",
      },
    },
  },
  async rewrites() {
    return [
      { source: "/api/:path*", destination: `${backendUrl}/api/:path*` },
      // login ด้วย Google: เริ่มที่ /oauth2/authorization/google แล้ว Google พากลับมาที่ /login/oauth2/code/google
      { source: "/oauth2/:path*", destination: `${backendUrl}/oauth2/:path*` },
      { source: "/login/oauth2/:path*", destination: `${backendUrl}/login/oauth2/:path*` },
    ];
  },
  experimental: {
    // ค่าเริ่มต้นตัดที่ 30 วินาที แต่การอ่าน PDF ใหญ่และสร้าง embedding อาจนานกว่านั้น
    proxyTimeout: 300_000,
  },
};

export default nextConfig;
