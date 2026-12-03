# rag-backend

Backend หลักของระบบ (Spring Boot 4.1 + Java 21 + Spring AI 2.0) ทำหน้าที่รับไฟล์จากหน้าเว็บ เรียก Python model service ให้อ่านและแปลงเป็น vector แล้วเก็บลง PostgreSQL + pgvector ค้นหาด้วย SQL และให้ LLM (Typhoon) ตอบคำถามพร้อมอ้างอิงหน้า

ทุก endpoint ยกเว้น `/api/health` ต้อง login ด้วย Google (ผ่านหน้าเว็บ) หรือส่ง header `X-API-KEY` (สำหรับสคริปต์) ไม่อย่างนั้นได้ 401

| Endpoint | ทำอะไร |
|---|---|
| `GET /api/health` | สถานะของ backend, ฐานข้อมูล และ model service (ไม่ต้อง login) |
| `GET /oauth2/authorization/google` | เริ่ม login ด้วย Google (หน้าเว็บพาไปเอง) กลับมาที่ `/login/oauth2/code/google` |
| `GET /api/auth/me` | ผู้ใช้ที่ login อยู่ และจำนวนคำถามที่ใช้ไปใน 24 ชั่วโมง |
| `POST /api/auth/logout` | ออกจากระบบ (ต้องส่ง header `X-XSRF-TOKEN`) |
| `POST /api/documents` | อัปโหลด PDF (form field `file`) แล้วรอจนประมวลผลเสร็จ ถ้าผู้ใช้คนนี้หรือเอกสารกลางมีไฟล์เดียวกันอยู่แล้ว (SHA-256 ตรงกัน) ส่งเอกสารเดิมกลับทันที |
| `GET /api/documents` | เอกสารกลาง + เอกสารของตัวเอง (ใหม่สุดก่อน) `shared=true` คือเอกสารกลาง |
| `GET /api/documents/{id}` | ข้อมูลเอกสาร 1 ไฟล์ (เอกสารของคนอื่นได้ 404) |
| `DELETE /api/documents/{id}` | ลบเอกสารของตัวเอง (เอกสารกลางได้ 403) |
| `GET /api/search?q=...&limit=5` | ค้น chunk ที่ตรงกับคำถามที่สุดในเอกสารที่เห็นได้ เพิ่ม `&documentIds=<uuid>` (ใส่ซ้ำได้) เพื่อค้นเฉพาะบางไฟล์ ลองวิธีค้นอื่นได้ด้วย `&mode=vector\|hybrid\|rrf&keywordSlots=1` (rrf ใช้ `&keywordWeight=0.5&rrfK=60`) ผลแต่ละชิ้นมี `score` (cosine) และ `keywordRank` (อันดับจากการค้นแบบ keyword) |
| `GET /api/chat/settings` | ค่าที่ใช้ตอบอยู่ (model, top-k, min-score, รูปแบบการส่ง chunk) ให้ eval บันทึกคู่กับผล |
| `POST /api/chat` | body `{"question": "..."}` ได้คำตอบที่มีรหัสอ้างอิง `[S1]` พร้อม chunk ที่ใช้ (`sources`) และ `found=false` ถ้าเอกสารไม่มีคำตอบ เพิ่ม `"documentIds": ["<uuid>", ...]` (ไม่เกิน 20) เพื่อค้นเฉพาะไฟล์ที่แนบในแชท ถ้าไม่ส่งค้นทุกเอกสารที่เห็นได้ ถามได้ไม่เกิน `CHAT_DAILY_LIMIT` ข้อใน 24 ชั่วโมง (เกินได้ 429) |

ทุก error ตอบเป็น `{"message": "..."}`

## เปิดใน IntelliJ

1. `File > Open` เลือกโฟลเดอร์ `D:\ThaiDocRAG\rag-backend` แล้วกด Trust Project รอ Maven โหลด dependency
2. `File > Project Structure > SDK` เลือก Java 21 (ตัวเดียวกับ ToothSeg)
3. คัดลอก `.env.example` เป็น `.env` แล้วใส่
   - `SPRING_DATASOURCE_PASSWORD` ให้ตรงกับ `DB_PASSWORD` ใน `D:\ThaiDocRAG\.env`
   - `TYPHOON_API_KEY` จาก https://playground.opentyphoon.ai (ห้าม commit)
   - `GOOGLE_CLIENT_ID` และ `GOOGLE_CLIENT_SECRET` จาก Google Auth Platform > Clients (Web application, redirect URI `http://localhost:3001/login/oauth2/code/google`)
   - `APP_API_KEY` สตริงสุ่มยาวๆ ให้ `eval/run_eval.py` ใช้แทนการ login (ไม่ตั้ง = ปิด)

   Spring Boot อ่านไฟล์ `.env` เอง (`spring.config.import` ใน `application.properties`) ไม่ต้องตั้ง environment variable ใน IntelliJ

## รัน

ต้องเปิด 2 อย่างนี้ก่อน: ฐานข้อมูล (`docker compose up -d` ที่ `D:\ThaiDocRAG`) และ model service (พอร์ต 8001)

จากนั้นกด Run ที่ `RagBackendApplication` หรือใน terminal:

```powershell
.\mvnw.cmd spring-boot:run
```

Flyway จะสร้างตารางให้เอง: `documents`, `chunks` (`V1__init_schema.sql`), `chat_logs` (`V2__chat_logs.sql`), คอลัมน์ `documents.content_hash` (`V3__document_hash.sql`) และตาราง `users` กับเจ้าของเอกสาร (`V4__users_and_owners.sql`)

ลองเรียก (ใช้ API key แทนการ login):

```powershell
curl.exe http://localhost:8081/api/health
curl.exe -H "X-API-KEY: <APP_API_KEY>" http://localhost:8081/api/documents
curl.exe -H "X-API-KEY: <APP_API_KEY>" -F "file=@D:\path\to\file.pdf" http://localhost:8081/api/documents
```

ไฟล์ที่อัปโหลดด้วย API key จะเป็นเอกสารกลางที่ผู้ใช้ทุกคนเห็น ส่วน login ต้องทำผ่านหน้าเว็บ (http://localhost:3001) เพราะ cookie ผูกกับ URL ของหน้าเว็บ

การถามหรือค้นด้วยภาษาไทยให้ลองจากหน้าเว็บ (`rag-frontend`) เพราะ PowerShell ส่งภาษาไทยเพี้ยนได้

ดูคำถามที่เคยถามทั้งหมด:

```sql
SELECT l.created_at, u.email, l.question, l.found, l.llm_ms, left(l.answer, 80)
FROM chat_logs l LEFT JOIN users u ON u.id = l.user_id
ORDER BY l.created_at DESC LIMIT 20;
```

## เทส

```powershell
.\mvnw.cmd test
```

ตอนนี้มีแค่ unit test ที่ไม่ต้องใช้ฐานข้อมูลและไม่เรียก LLM จริง (รวมกฎสิทธิ์ใน `ViewerTest` และ API key ใน `ApiKeyAuthenticationFilterTest`)

## โครงสร้าง

```
client/    ModelServiceClient เรียก Python ผ่าน RestClient (/ingest, /embed, /health)
document/  Document (JPA entity), DocumentService ขั้นตอนอัปโหลด, DocumentController
chunk/     ChunkRepository ใช้ JdbcTemplate/JdbcClient กับคอลัมน์ vector, PgVector แปลง float[] เป็นข้อความ
search/    SearchService ค้นด้วย vector, SearchController
chat/      ChatService (RAG), PromptBuilder กติกาและข้อความที่ส่งให้ LLM, CitationParser อ่านเลขอ้างอิง, ChatLogRepository
web/       HealthController, ApiExceptionHandler
auth/      SecurityConfig (login ด้วย Google, CSRF, 401), AppOidcUserService บันทึกผู้ใช้, ApiKeyAuthenticationFilter, Viewer สิทธิ์การเห็นเอกสาร
```

## ทำไมออกแบบแบบนี้

- `documents` ใช้ JPA เหมือน ToothSeg ส่วน `chunks` ใช้ SQL ตรงๆ เพราะต้องใช้ type `vector` และ operator `<=>` ของ pgvector
- `DocumentService.upload` ไม่ใส่ `@Transactional` ทั้งเมธอด เพราะการรอ Python อาจนานหลายนาที ไม่ควรถือ connection ฐานข้อมูลค้างไว้ จึงเปิด transaction แค่ตอนบันทึก chunk ทั้งหมดพร้อมเปลี่ยนสถานะเป็น READY
- ถ้ามีขั้นไหนล้ม เอกสารจะถูกบันทึกเป็น `FAILED` พร้อมข้อความ error ไม่หายเงียบ
- เก็บ SHA-256 ของไฟล์ไว้ใน `content_hash` ผู้ใช้แนบไฟล์เดิมซ้ำในแชทใหม่ได้ทันที ไม่ต้องอ่านและสร้าง embedding ใหม่ และไม่เกิด chunk ซ้ำที่ทำให้ผลค้นหาเพี้ยน
- ค้นเฉพาะไฟล์ที่แนบ (`ChunkRepository.search(..., documentIds)`) ดึง chunk ของไฟล์เหล่านั้นด้วย CTE แบบ `MATERIALIZED` ก่อนแล้วเรียงระยะแบบตรงตัว เพราะถ้าใช้ HNSW index แล้วค่อยกรอง เอกสารเล็กๆ อาจโดนกรองจนเหลือไม่ถึง k ชิ้น (เอกสารหนึ่งมีไม่กี่ร้อยชิ้น เรียงตรงตัวยังเร็ว)
- **ค้นแบบ hybrid (`SEARCH_MODE=hybrid` ค่าเริ่มต้น):** ค้นตามความหมาย (pgvector) คู่กับค้นแบบ keyword การค้นแบบ keyword ช่วยคำที่ embedding จับไม่ได้ เช่น รหัสสาขา "M02" หรือชื่อเฉพาะ
  - 4 ชิ้นแรกเป็นผลค้นตามความหมายตามเดิม ช่องสุดท้าย (`SEARCH_KEYWORD_SLOTS=1`) เป็นชิ้นที่ตรงคำค้นมากที่สุดที่ยังไม่อยู่ใน 4 ชิ้นนั้น ถ้าไม่มีชิ้นไหนตรงคำค้นก็เป็นผลค้นตามความหมายอันดับ 5 ตามเดิม
  - ไม่ใช้ Reciprocal Rank Fusion (`SEARCH_MODE=rrf` เก็บไว้เทียบ) เพราะวัดแล้ว:
    - รวมอันดับทุกช่อง คำถามภาษาพูดที่มีแต่คำทั่วไป เช่น "จะจบต้องได้เกรดเฉลี่ยอย่างน้อยเท่าไร" ชิ้นที่ถูกหลุดจาก 5 อันดับแรก
    - เติมช่องท้ายด้วยอันดับรวม ชิ้นที่ตรงคำค้นอันดับ 1 แต่ค้นตามความหมายได้อันดับท้ายๆ (แถว M02) แพ้ชิ้นที่ได้อันดับกลางๆ ทั้งสองแบบ (แถว M04/M07 หน้าเดียวกัน) LLM จึงยังตอบว่าไม่พบ
  - ตัดคำไทยด้วย PyThaiNLP (newmm) ตัวเดียวกับตอนอัปโหลด คำของ chunk เก็บไว้แล้วใน `chunks.content_tokens` คำของคำถามได้จาก `/embed` ของ model service (ขอพร้อม vector ครั้งเดียว) โดยตัดคำถาม/คำลงท้ายออก
  - ให้คะแนนด้วย BM25 ใน SQL เอง ไม่ใช้ full-text search ของ Postgres เพราะ `ts_rank` ไม่มี idf คำที่เจอทุก chunk อย่าง "สาขา" จะหนักเท่าคำหายากอย่าง "02" และ Postgres ไม่มีตัวตัดคำไทย
  - BM25 คิดจาก chunk ชุดเดียวกับที่ค้น (เอกสารที่เห็นได้หรือไฟล์ที่แนบ) คำที่หายากในเอกสารนั้นจึงได้น้ำหนักมาก
  - ชิ้นที่ตรงคำค้นอยู่ใน top-k ส่งให้ LLM ได้แม้ cosine ต่ำกว่า `min-score` (รหัสอย่าง "M02" ให้ cosine ต่ำแม้ตรงตัวอักษร)
  - ถ้า model service ยังเป็นรุ่นเก่าที่ไม่คืนคำสำคัญ จะค้นด้วย vector อย่างเดียวเอง ไม่ล้ม
- Typhoon มี API แบบเดียวกับ OpenAI จึงใช้ `spring-ai-starter-model-openai` แล้วเปลี่ยนแค่ `base-url` กับ `model` ใน `application.properties` จะเปลี่ยนไปใช้ LLM เจ้าอื่นก็แก้แค่ 3 ค่านี้
- กันการแต่งคำตอบ 3 ชั้น
  1. ตัด chunk ที่คะแนนต่ำกว่า `app.chat.min-score` ถ้าไม่เหลือเลยตอบ "ไม่พบข้อมูลนี้ในเอกสาร" โดยไม่เรียก LLM
  2. system prompt สั่งให้ตอบจากข้อมูลอ้างอิงเท่านั้น และบอกประโยคที่ต้องตอบเมื่อหาไม่เจอ
  3. บอก LLM ว่าข้อความในเอกสารเป็นข้อมูล ไม่ใช่คำสั่ง (กัน prompt injection จากไฟล์ที่อัปโหลด)
- chunk ที่ส่งให้ LLM ติดรหัส `[S1]`, `[S2]`, ... แทนเลขเปล่า เพราะระเบียบมีเลข "ข้อ 14" อยู่แล้ว ถ้าใช้ `[1]` โมเดลอาจเขียน `[14]` โดยหมายถึงข้อ 14 จากนั้น `CitationParser` แปลงรหัสกลับเป็น chunk ที่ส่งไป หน้าเว็บจึงแสดงชื่อไฟล์และหน้าได้ถูก
- `CitationVerifier` ตรวจเลขอ้างอิงหลัง LLM ตอบ โดยดูว่าแต่ละประโยคมี trigram (ตัวอักษร 3 ตัวติดกัน) ซ้ำกับชิ้นไหนมากที่สุด ถ้าโมเดลอ้างผิดชิ้นหรือลืมอ้าง จะแก้ให้ ส่วนประโยคสั้นหรือไม่ตรงกับชิ้นไหนชัดเจนจะไม่แตะ ปิดได้ด้วย `CHAT_VERIFY_CITATIONS=false`
- ทุกคำถามถูกบันทึกใน `chat_logs` (ใครถาม ส่ง chunk ไหน อ้างถึงชิ้นไหน ใช้เวลาเท่าไร) ไว้วัดผลและนับโควตาต่อวัน

### Login และสิทธิ์ (สัปดาห์ 4)

- **Login ฝั่ง server:** Spring Security ทำ OAuth2 authorization code กับ Google เอง client secret อยู่ที่ backend เท่านั้น หน้าเว็บไม่เคยถือ token ของ Google จำผู้ใช้ด้วย session cookie แบบ HttpOnly
- **Origin เดียว:** Next.js ส่งต่อ `/api`, `/oauth2`, `/login/oauth2` มาที่ backend เบราว์เซอร์จึงคุยกับ `http://localhost:3001` อย่างเดียว ไม่ต้องตั้ง CORS และ cookie ไม่ข้าม origin
- **CSRF:** เพราะใช้ cookie จึงต้องกัน CSRF ใช้ cookie `XSRF-TOKEN` + header `X-XSRF-TOKEN` (`csrf.spa()`) `/api/auth/me` เป็นจังหวะที่ cookie นี้ถูกเขียนหลัง login
- **เอกสารแยกตามผู้ใช้:** `documents.owner_id` ทุกคำค้นและคำถามกรองด้วย `owner_id IS NULL OR owner_id = ผู้ใช้` ใน SQL เดียวกับการค้น vector แม้แอบส่ง id เอกสารของคนอื่นมาใน `documentIds` ก็ถูกตัดทิ้ง เอกสารของคนอื่นตอบ 404 ไม่บอกว่ามีอยู่
- **เอกสารกลาง:** `owner_id = NULL` คือไฟล์ตัวอย่างที่อัปโหลดก่อนมี login หรืออัปโหลดด้วย API key ทุกคนอ่านได้ ลบได้เฉพาะ API key
- **ไฟล์ซ้ำ:** ใช้เอกสารเดิมเฉพาะเมื่อเป็นของตัวเองหรือเอกสารกลาง ไฟล์เดียวกันของคนอื่นไม่นับ ไม่อย่างนั้นจะรู้ได้ว่าคนอื่นมีไฟล์อะไร
- **โควตา:** `CHAT_DAILY_LIMIT` คำถามต่อผู้ใช้ใน 24 ชั่วโมง นับจาก `chat_logs` กันโควตา Typhoon API key หมด
- **การค้นเมื่อมีหลายผู้ใช้:** ดึง chunk ที่เห็นได้ออกมาก่อน (CTE `MATERIALIZED`) แล้วเรียงแบบตรงตัวทุกครั้ง ไม่ใช้ HNSW index เพราะถ้าใช้ index แล้วค่อยกรอง chunk ของคนอื่นอาจกินที่จน k ชิ้นของเราหายไป ผู้ใช้คนหนึ่งมีไม่กี่พันชิ้นจึงยังเร็ว ถ้าโตกว่านี้ใช้ `hnsw.iterative_scan` ของ pgvector 0.8
- **Allowlist:** ตั้ง `APP_ALLOWED_EMAILS` เพื่อให้เฉพาะบางอีเมล login ได้ (เหมาะตอน deploy ให้คนที่เชิญมาลอง)
