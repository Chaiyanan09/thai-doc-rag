# Python model service (PDF reading, Thai chunking, bge-m3 embeddings)
FROM python:3.13-slim

# torch แบบ CPU เล็กกว่ารุ่น CUDA หลาย GB ถ้าจะใช้ GPU ให้ build ด้วย docker-compose.gpu.yml (cu126)
ARG TORCH_INDEX=https://download.pytorch.org/whl/cpu

ENV PYTHONDONTWRITEBYTECODE=1 \
    PYTHONUNBUFFERED=1 \
    HF_HOME=/hf-cache \
    PYTHAINLP_DATA=/tmp/pythainlp-data

WORKDIR /app

# ลง torch ก่อน ไม่อย่างนั้น sentence-transformers จะดึง torch รุ่น CUDA จาก PyPI มาแทน
RUN --mount=type=cache,target=/root/.cache/pip \
    pip install torch --index-url "$TORCH_INDEX"
COPY requirements.txt .
RUN --mount=type=cache,target=/root/.cache/pip \
    pip install -r requirements.txt

COPY app ./app

RUN useradd --create-home --uid 10001 app && mkdir -p /hf-cache && chown app /hf-cache
USER app

EXPOSE 8001
# โหลดโมเดลตอนเริ่ม (ครั้งแรกดาวน์โหลด bge-m3 ราว 2.3 GB ไปไว้ที่ /hf-cache ซึ่ง mount จาก ./hf-cache)
HEALTHCHECK --interval=15s --timeout=5s --start-period=300s --retries=5 \
    CMD python -c "import urllib.request; urllib.request.urlopen('http://127.0.0.1:8001/health', timeout=4)"
CMD ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8001"]
