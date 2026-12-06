# ThaiDocRAG

Ask questions about Thai PDF documents and get answers that cite the page they came from. If the document doesn't answer the question, it says so instead of guessing.

ระบบถามตอบจากเอกสาร PDF ภาษาไทย (RAG) ตอบพร้อมอ้างอิงหน้า ถ้าเอกสารไม่มีคำตอบจะบอกว่าไม่พบ รายละเอียดภาษาไทยอยู่[ด้านล่าง](#รายละเอียด-ภาษาไทย)

```
Browser ──> Next.js (3001) ──/api, /oauth2──> Spring Boot (8081) ──> Python FastAPI (8001)   PDF reading, Thai word splitting, bge-m3
                                                 │   ├──> Typhoon API (LLM)
                                                 │   └──> Google (login)
                                                 └──> PostgreSQL 18 + pgvector (5433)
```

## How it works

- **Reading PDFs** (Python, PyMuPDF): tables are read row by row as `column: value`, so a row from a long table still says what each number means. Faculty and program headings are carried onto the next page, because in admission announcements a heading often sits at the bottom of one page while its conditions start on the next.
- **Search** (PostgreSQL + pgvector): bge-m3 embeddings find chunks by meaning, but they miss exact codes and names like "M02". So there is also a BM25 keyword search over Thai words split with PyThaiNLP. Postgres has no Thai tokenizer, so the words are stored at upload and BM25 is computed in SQL. The first 4 results come from the embedding search, and the 5th is the best keyword match that isn't already in the list.
- **Answering** (Spring Boot, Spring AI, Typhoon): the LLM gets the chunks tagged S1–S5 and has to cite them. Afterwards each sentence is matched to the chunk it came from, and wrong or missing citation numbers are fixed. If no chunk is close enough to the question, it answers "not found" without calling the LLM.
- **Users**: Google login. Each user sees their own documents plus a few shared samples. Scripts use an API key instead, and there is a daily question limit.

## Results

99 hand-written questions over three real documents and one sample, checked automatically by `eval/run_eval.py`. An answer counts as correct when it has the key facts and cites a correct page, or says "not found" when the document has no answer. The held-out set was written after the prompt was frozen and isn't used for tuning.

| Question set | First run | Now |
|---|---|---|
| Sample regulation, 40 questions | 82.5% | 97.5% |
| Naresuan University regulations, 22 | 81.8% | 86.4% |
| Kasetsart Sriracha admission announcement (table-heavy), 19 | 52.6% | 94.7% |
| Naresuan held-out, 18 | 18/18 (16/18 checked by hand) | 16/18 |

Each number is a single run, and the LLM's answers move by about ±2 questions between runs. In every set the right page is in the top 5 search results for every question that has an answer, and every question with no answer in the document gets "not found".

Known problems:
- Answers to regulation questions are sometimes incomplete. Asked for the maximum study time, it now gives only the part-time limit. This started after keyword search brought in a chunk about the minimum study time.
- 2 of the 18 held-out answers are wrong. One of them was already wrong when I first checked the answers by hand.
- One admission answer includes a phrase the document doesn't say.
- Scanned PDFs without a text layer can't be read yet.

The full experiment log, including what didn't work, is in `eval/README.md` (in Thai).

## Running it

You need Docker, a Typhoon API key (free at https://playground.opentyphoon.ai) and a Google OAuth client of type Web application with the redirect URI `http://localhost:3001/login/oauth2/code/google` (add your own email as a test user).

```powershell
copy .env.example .env                                     # DB_PASSWORD
copy rag-backend\.env.example rag-backend\.env              # same DB password, TYPHOON_API_KEY, GOOGLE_CLIENT_ID/SECRET, APP_API_KEY (any random string, for eval scripts)
copy rag-model-service\.env.example rag-model-service\.env
docker compose --profile app up -d --build
```

Then open http://localhost:3001 and sign in with Google. The first build takes 5–15 minutes, and on its first start the model service downloads bge-m3 (about 2.3 GB) into `hf-cache/`.

## รายละเอียด (ภาษาไทย)

ผู้ใช้ login ด้วย Google แต่ละคนเห็นเฉพาะเอกสารของตัวเองกับเอกสารตัวอย่างกลาง

| โฟลเดอร์ | เปิดด้วย | ภาษา / เครื่องมือ | พอร์ต |
|---|---|---|---|
| `rag-frontend` | VS Code | Next.js 16, TypeScript, Tailwind | 3001 |
| `rag-backend` | IntelliJ | Spring Boot 4.1, Java 21, JPA, Flyway | 8081 |
| `rag-model-service` | VS Code | Python, FastAPI, PyMuPDF, PyThaiNLP, bge-m3 | 8001 |
| `docker-compose.yml` | - | PostgreSQL 18 + pgvector (และทั้งระบบด้วย `--profile app`) | 5433 |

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

- model service ใช้โมเดลที่โหลดไว้แล้วใน `hf-cache/` ไม่ต้องดาวน์โหลดใหม่ และใช้ CPU เป็นค่าเริ่มต้น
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

รันชุดละครั้ง คำตอบของ LLM แกว่งได้ราว ±2 ข้อต่อรอบ ทุกชุดค้นเจอหน้าที่ถูกใน 5 อันดับแรกครบทุกข้อที่เอกสารมีคำตอบ และข้อที่เอกสารไม่มีคำตอบ ตอบว่าไม่พบถูกทุกข้อ

ตัวอย่างข้อที่ยังผิด: n12 ตอบแค่กรณีเรียนไม่เต็มเวลา (เริ่มหลังเพิ่มการค้นแบบ keyword เพราะได้ชิ้นจากหน้า 10 เข้ามาแทน), h03 กับ h11 ในชุดที่ไม่เคยเห็น (h11 ผิดตั้งแต่ตรวจด้วยคนรอบแรก), k06 มีคำที่เอกสารไม่ได้บอก รายละเอียดการทดลองและข้อจำกัดอยู่ใน `eval/README.md`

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
