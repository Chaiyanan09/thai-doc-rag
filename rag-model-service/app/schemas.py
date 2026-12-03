from pydantic import BaseModel, Field


class ChunkOut(BaseModel):
    index: int
    page: int
    text: str
    tokens: str


class IngestResponse(BaseModel):
    filename: str
    page_count: int
    chunks: list[ChunkOut]
    empty_pages: list[int]


class EmbedRequest(BaseModel):
    texts: list[str] = Field(min_length=1)
    keywords: bool = False  # true = คืนคำสำคัญของแต่ละข้อความด้วย (ใช้กับคำถาม สำหรับค้นแบบ keyword)


class EmbedResponse(BaseModel):
    model: str
    dim: int
    vectors: list[list[float]]
    keywords: list[list[str]] | None = None


class HealthResponse(BaseModel):
    status: str
    model: str
    model_loaded: bool
    device: str | None = None  # "cuda:0" = ใช้ GPU, "cpu" = ใช้ CPU
