# ThaiDocRAG

ระบบถามตอบจากเอกสาร PDF ภาษาไทย (RAG) ตอบพร้อมอ้างอิงหน้า ถ้าเอกสารไม่มีคำตอบจะบอกว่าไม่พบ

![หน้าแชท: คำตอบพร้อมเลขอ้างอิงและชิ้นเอกสารที่ใช้](docs/screenshot.png)

```
เบราว์เซอร์ ──> Next.js (3001) ──/api, /oauth2──> Spring Boot (8081) ──> Python FastAPI (8001)   อ่าน PDF, ตัดคำไทย, bge-m3
                                                   │   ├──> Typhoon API (LLM)
                                                   │   └──> Google (login)
                                                   └──> PostgreSQL 18 + pgvector (5433)
```

ผู้ใช้ login ด้วย Google แต่ละคนเห็นเฉพาะเอกสารของตัวเองกับเอกสารตัวอย่างกลาง

| โฟลเดอร์ | เปิดด้วย | ภาษา / เครื่องมือ | พอร์ต |
|---|---|---|---|
| `rag-frontend` | VS Code | Next.js 16, TypeScript, Tailwind | 3001 |
| `rag-backend` | IntelliJ | Spring Boot 4.1, Java 21, JPA, Flyway | 8081 |
| `rag-model-service` | VS Code | Python, FastAPI, PyMuPDF, PyThaiNLP, bge-m3 | 8001 |
| `docker-compose.yml` | - | PostgreSQL 18 + pgvector (และทั้งระบบด้วย `--profile app`) | 5433 |

## ทำงานอย่างไร

- **อ่าน PDF** (Python, PyMuPDF): อ่านตารางทีละแถวเป็น `ชื่อคอลัมน์: ค่า` แถวที่อยู่กลางตารางยาวๆ จึงยังรู้ว่าตัวเลขแต่ละตัวคืออะไร และพาหัวข้อคณะ/สาขาต่อไปหน้าถัดไปด้วย เพราะประกาศรับสมัครมักมีหัวข้ออยู่ท้ายหน้า แต่เงื่อนไขไปเริ่มอีกหน้า
- **ค้นหา** (PostgreSQL + pgvector): ใช้ embedding ของ bge-m3 ค้นตามความหมาย แต่วิธีนี้หารหัสหรือชื่อเฉพาะอย่าง "M02" ไม่ค่อยเจอ จึงค้นแบบ keyword ด้วย BM25 บนคำที่ตัดด้วย PyThaiNLP ควบคู่ไปด้วย Postgres ไม่มีตัวตัดคำไทย จึงเก็บคำที่ตัดแล้วไว้ตั้งแต่ตอนอัปโหลด แล้วคำนวณ BM25 ใน SQL ผลค้น 4 อันดับแรกมาจากการค้นตามความหมาย อันดับที่ 5 เป็นชิ้นที่ตรงคำค้นที่สุดที่ยังไม่อยู่ในรายการ
- **ตอบ** (Spring Boot, Spring AI, Typhoon): ส่งชิ้นเอกสารให้ LLM โดยติดป้าย S1–S5 และให้อ้างอิงตามป้าย จากนั้นตรวจว่าแต่ละประโยคมาจากชิ้นไหนจริง แล้วแก้เลขอ้างอิงที่ผิดหรือขาด ถ้าไม่มีชิ้นไหนใกล้เคียงคำถามพอ จะตอบว่าไม่พบโดยไม่เรียก LLM
- **ผู้ใช้**: login ด้วย Google สคริปต์ใช้ API key แทน และจำกัดจำนวนคำถามต่อวัน

## ตั้งค่าครั้งแรก

ทำตามลำดับ รายละเอียดอยู่ใน README ของแต่ละโฟลเดอร์

1. **ฐานข้อมูล** (PowerShell ที่ `D:\ThaiDocRAG`, เปิด Docker Desktop ก่อน)
   ```powershell
   copy .env.example .env      # แล้วแก้ DB_PASSWORD
   docker compose up -d
   docker compose ps           # รอจน STATUS เป็น healthy
   ```
2. **Model service**: ทำตาม `rag-model-service/README.md` (สร้าง venv, `pip install`, คัดลอก `.env`)
3. **Google login**: สร้าง OAuth client แบบ Web application ใน Google Auth Platform (https://console.cloud.google.com) ใส่ redirect URI `http://localhost:3001/login/oauth2/code/google` และเพิ่มอีเมลของตัวเองใน Audience > Test users
4. **Backend**: เปิด `rag-backend` ใน IntelliJ, คัดลอก `.env.example` เป็น `.env` แล้วใส่รหัสผ่านเดียวกับข้อ 1, `TYPHOON_API_KEY` (สมัครฟรีที่ https://playground.opentyphoon.ai), `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET` และ `APP_API_KEY` (สตริงสุ่ม ให้สคริปต์ eval ใช้)
5. **Frontend**: `npm install` (ถ้า backend ไม่ได้อยู่ที่ `http://localhost:8081` ให้คัดลอก `.env.example` เป็น `.env.local` แล้วแก้ `BACKEND_URL`)

## รันทุกวัน

1. `docker compose up -d` (ถ้า container ยังไม่รัน)
2. model service: `uvicorn app.main:app --port 8001 --env-file .env --reload`
3. backend: กด Run ใน IntelliJ
4. frontend: `npm run dev` แล้วเปิด http://localhost:3001 แล้ว login ด้วย Google

ต้องเปิดผ่าน http://localhost:3001 เท่านั้น (ไม่ใช่ 127.0.0.1) เพราะ Google ส่งกลับมาที่ URL นี้ และ cookie ของการ login ผูกกับชื่อนี้

## รันทั้งระบบด้วย Docker Compose

ไม่ต้องเปิด IntelliJ, uvicorn หรือ npm (ปิดของเดิมก่อน เพราะใช้พอร์ตเดียวกัน) ใช้ไฟล์ `.env` ชุดเดียวกับตอนพัฒนา

```powershell
docker compose --profile app up -d --build   # ครั้งแรก build ราว 5-15 นาที
docker compose --profile app ps              # รอจน model service เป็น healthy (โหลด bge-m3)
docker compose --profile app logs -f backend # ดู log
docker compose --profile app down            # ปิดทั้งหมด ข้อมูลยังอยู่ใน volume
```

- model service ใช้โมเดลใน `hf-cache/` ถ้ายังว่าง ครั้งแรกจะดาวน์โหลด bge-m3 ราว 2.3 GB และใช้ CPU เป็นค่าเริ่มต้น
- ใช้ GPU: `docker compose -f docker-compose.yml -f docker-compose.gpu.yml --profile app up -d --build` (Docker Desktop แบบ WSL 2 + ไดรเวอร์ NVIDIA, image ใหญ่ขึ้นหลาย GB)
- `docker compose up -d` แบบไม่ใส่ `--profile app` ยังเปิดแค่ฐานข้อมูลเหมือนเดิม

## ลองใช้

1. แถบสถานะบนหน้าเว็บต้องเป็นสีเขียวครบ 3 ตัว
2. กดปุ่ม **+** ในช่องพิมพ์แล้วเลือก `sample-docs/sample-regulation-th.pdf` (หรือ PDF ภาษาไทยที่เป็นข้อความ ไม่ใช่สแกน) หรือลากไฟล์มาวางในหน้าแชท
3. ถามคำถามจาก `sample-docs/test-questions.md` คำตอบควรมีเลขอ้างอิงที่ชี้ไปหน้าที่ถูก และข้อ "หอพัก" ต้องตอบว่าไม่พบ

ไฟล์ที่แนบในแชทจะจำกัดการค้นเฉพาะไฟล์นั้น ถ้าไม่แนบอะไรเลยระบบค้นจากเอกสารทั้งหมดของผู้ใช้คนนั้นรวมกับเอกสารตัวอย่าง (`eval/run_eval.py` ใช้ `APP_API_KEY` แทนการ login และค้นเฉพาะไฟล์ที่ชุดคำถามระบุไว้ ดู `eval/README.md`)

เอกสารที่อัปโหลดก่อนมีระบบ login (เช่นไฟล์ตัวอย่าง) กลายเป็นเอกสารกลางที่ทุกคนเห็นและลบไม่ได้ ไฟล์ที่อัปโหลดหลังจากนี้เป็นของคนที่อัปโหลด

## วัดผล

| ชุดคำถาม | ครั้งแรก | ตอนนี้ |
|---|---|---|
| เอกสารตัวอย่าง 40 ข้อ | ตอบถูก 82.5%, อ้างอิงถูกหน้า 82.9% | **97.5%**, **100%** |
| เอกสารจริง (ข้อบังคับ ม.นเรศวร 2559) 22 ข้อ | ตอบถูก 81.8%, อ้างอิงถูกหน้า 80.0% | **86.4%**, **90.0%** |
| เอกสารจริง (ประกาศรับสมัคร มก.ศรีราชา ตารางเยอะ) 19 ข้อ | ตอบถูก 52.6%, อ้างอิงถูกหน้า 70.6% | **94.7%**, **100%** |
| ม.นเรศวร ชุดที่ระบบไม่เคยเห็น 18 ข้อ (เขียนหลังล็อก prompt) | 18/18 ตามเกณฑ์อัตโนมัติ, 16/18 เมื่อตรวจคำตอบด้วยคน | **16/18**, อ้างอิงถูกหน้า **100%** |

ตอบถูก = มีข้อมูลสำคัญครบและอ้างอิงถูกหน้า หรือตอบว่าไม่พบเมื่อเอกสารไม่มีคำตอบ รันชุดละครั้ง คำตอบของ LLM แกว่งได้ราว ±2 ข้อต่อรอบ ทุกชุดค้นเจอหน้าที่ถูกใน 5 อันดับแรกครบทุกข้อที่เอกสารมีคำตอบ และข้อที่เอกสารไม่มีคำตอบ ตอบว่าไม่พบถูกทุกข้อ

ตัวอย่างข้อที่ยังผิด: n12 ตอบแค่กรณีเรียนไม่เต็มเวลา (เริ่มหลังเพิ่มการค้นแบบ keyword เพราะได้ชิ้นจากหน้า 10 เข้ามาแทน), h03 กับ h11 ในชุดที่ไม่เคยเห็น (h11 ผิดตั้งแต่ตรวจด้วยคนรอบแรก), k06 มีคำที่เอกสารไม่ได้บอก, k04 ผ่านเกณฑ์อัตโนมัติแต่ตีความเงื่อนไขผิด (ตรวจด้วยคน) และยังอ่าน PDF ที่เป็นภาพสแกนไม่ได้ รายละเอียดการทดลองและข้อจำกัดอยู่ใน `eval/README.md`

ชุดคำถามพร้อมตัวรันอัตโนมัติอยู่ใน `eval/` รันได้ด้วย `py eval\run_eval.py` (ชุดตัวอย่าง) หรือ `py eval\run_eval.py --questions eval\questions-nu.json` (เอกสารจริง) แล้วเทียบผลแต่ละรอบด้วย `eval\compare.py`

## ดูข้อมูลในฐานข้อมูล

```powershell
docker exec -it thairag-db psql -U rag_app -d thairag
```

```sql
SELECT d.filename, d.status, d.page_count, d.chunk_count, coalesce(u.email, '(เอกสารกลาง)') AS owner
FROM documents d LEFT JOIN users u ON u.id = d.owner_id;
SELECT page_number, left(content, 80) FROM chunks ORDER BY id LIMIT 5;
```

หรือใน IntelliJ Database tool: host `localhost`, port `5433`, database `thairag`, user `rag_app`

## ถ้าไม่อยากใช้ Docker

ติดตั้ง pgvector เข้า PostgreSQL 18 ที่มีในเครื่อง ต้องคอมไพล์ด้วย Visual Studio (C++ Build Tools) ตามขั้นตอน Windows ใน https://github.com/pgvector/pgvector
จากนั้นสร้าง role `rag_app` และ database `thairag` แล้วเปลี่ยน `SPRING_DATASOURCE_URL` เป็นพอร์ต 5432

## แผน

- สัปดาห์ 1: นำเข้าเอกสาร + ค้นหาด้วย vector ✅
- สัปดาห์ 2: หน้าแชท + Spring AI ให้ LLM (Typhoon) ตอบพร้อมอ้างอิงหน้า ✅
- สัปดาห์ 3: ชุดคำถามทดสอบ + ปรับ prompt และตัวตรวจอ้างอิงจากผลวัด ✅
- สัปดาห์ 4: login ด้วย Google + เอกสารแยกตามผู้ใช้, Docker Compose ครบทุก service ✅, deploy (ยังไม่ทำ)
- เพิ่มเติม: อ่านตารางพร้อมชื่อคอลัมน์ + หัวข้อข้ามหน้าใน PDF ✅, ค้นแบบ hybrid (BM25 + vector) ✅
