"""คำสำคัญของคำถาม สำหรับการค้นแบบ keyword (BM25) ที่ backend ทำคู่กับการค้นด้วย embedding.

ตัดคำด้วย to_tokens ตัวเดียวกับที่ใช้ตอนสร้าง chunk (เก็บไว้ใน chunks.content_tokens) คำจะได้ตรงกัน
แล้วตัดคำถาม/คำลงท้าย/คำเชื่อมออก ส่วนคำทั่วไปที่ยังเหลือ BM25 ให้น้ำหนักน้อยเองอยู่แล้ว

ไม่ใช้ thai_stopwords ของ PyThaiNLP เพราะรายการนั้นตัดคำที่มีความหมายในเอกสารแบบนี้ไปด้วย
เช่น "รับ" (รับกี่คน), "สูงสุด", "ภายใน", "ก่อน", "หลัง", "นาน"
"""

import re

from .chunker import to_tokens

STOPWORDS = frozenset(
    """
    อะไร ไหม มั้ย ไหมคะ ไหมครับ เท่าไหร่ เท่าไร กี่ บ้าง ยังไง อย่างไร ไหน อันไหน เมื่อไหร่ เมื่อไร ใคร ทำไม
    หรือไม่ หรือเปล่า เปล่า ป่าว รึเปล่า
    ครับ ค่ะ คะ นะ นะคะ นะครับ จ้ะ จ๊ะ จ้า ฮะ
    ที่ และ หรือ ของ ใน การ ความ คือ เป็น ได้ จะ ก็ ว่า ให้ กับ แล้ว ถ้า มี ไป มา อยู่ นี้ นั้น ซึ่ง โดย จาก ถึง
    ต้อง ไม่ ได้ไหม ด้วย อีก เลย แค่ ยัง
    ผม ฉัน หนู เรา เขา คุณ
    """.split()
)
_HAS_WORD = re.compile(r"[0-9a-zก-ฮ]")


def query_keywords(text: str) -> list[str]:
    """คำสำคัญของคำถาม ไม่ซ้ำ เรียงตามลำดับที่เจอ"""
    seen: list[str] = []
    for token in to_tokens(text).split(" "):
        if token and token not in STOPWORDS and _HAS_WORD.search(token) and token not in seen:
            seen.append(token)
    return seen
