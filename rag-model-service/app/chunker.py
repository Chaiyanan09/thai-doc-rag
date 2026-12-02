"""ตัดข้อความแต่ละหน้าเป็น chunk โดยไม่ตัดกลางคำภาษาไทย.

ลำดับการแบ่ง: ย่อหน้า -> ช่องว่าง -> คำ (PyThaiNLP newmm)
แล้วค่อยรวมชิ้นเล็กๆ กลับเป็น chunk ที่ยาวไม่เกิน max_chars
chunk หนึ่งอยู่ในหน้าเดียวเสมอ เพื่อให้อ้างอิงเลขหน้าได้ตรง

chunk ที่เริ่มกลางหัวข้อ (รวมถึงต่อจากหน้าก่อน) จะมีบรรทัด "หัวข้อ: ..." นำหน้า
เช่น เงื่อนไขของสาขาที่ถูกตัดไปอยู่ต้นหน้าถัดไปจะยังรู้ว่าเป็นของสาขาไหน
ใส่เฉพาะหัวข้อระดับ 2-3 (คณะ, สาขาวิชา, แถวหัวกลุ่มในตาราง) ที่บอกว่าเนื้อหาเป็นของใคร
ไม่ใส่หัวข้อระดับ 1 (ข้อ 10, หมวด 3, "5. คุณสมบัติ...") เพราะกว้างเกินไป ใส่แล้ว embedding ของ chunk
ที่พูดเรื่องย่อยเพี้ยนไปทางชื่อหัวข้อ วัดแล้วการค้นในข้อบังคับ ม.นเรศวร แย่ลง (รีไทร์, วิชาตัวต่อ)
"""

import re
from dataclasses import dataclass

from pythainlp.tokenize import word_tokenize
from pythainlp.util import normalize

from .pdf_reader import PageText

_SPACES = re.compile(r"[ \t ​]+")
_MIN_CHUNK_CHARS = 10  # สั้นกว่านี้ถือว่าเป็นเศษ เช่น เลขหน้าเดี่ยวๆ
_HEADING_AT_START = 20  # หัวข้อที่อยู่ภายในตัวอักษรช่วงแรกนี้ของ chunk นับว่า chunk เริ่มที่หัวข้อนั้น (ข้ามเลขหน้า)
_HEADING_SEEN = 250  # หัวข้อที่ปรากฏอยู่แล้วในช่วงต้นของ chunk ไม่ต้องใส่ซ้ำ
PREFIX_MIN_LEVEL = 2  # หัวข้อระดับ 1 ใช้แค่ล้างหัวข้อระดับล่าง ไม่ใส่นำหน้า chunk
CONTEXT_LABEL = "หัวข้อ: "


@dataclass
class Chunk:
    index: int
    page: int
    text: str
    tokens: str  # คำที่ตัดแล้วคั่นด้วยช่องว่าง ใช้กับการค้นหาแบบ keyword (สัปดาห์ 3)


def clean_text(text: str) -> str:
    text = normalize(text)  # จัดลำดับสระ/วรรณยุกต์ที่เพี้ยน และลบอักขระล่องหน
    lines = [_SPACES.sub(" ", line).strip() for line in text.split("\n")]
    return "\n".join(line for line in lines if line)


def _units(text: str, max_chars: int) -> list[tuple[str, str]]:
    """แตกข้อความเป็นชิ้น (ตัวคั่นที่อยู่หน้าชิ้น, ชิ้น) โดยแต่ละชิ้นยาวไม่เกิน max_chars."""
    units: list[tuple[str, str]] = []
    for para in text.split("\n"):
        para = para.strip()
        if not para:
            continue
        para_sep = "\n" if units else ""
        if len(para) <= max_chars:
            units.append((para_sep, para))
            continue
        for i, phrase in enumerate(para.split(" ")):
            if not phrase:
                continue
            sep = para_sep if i == 0 else " "
            if len(phrase) <= max_chars:
                units.append((sep, phrase))
                continue
            # ข้อความไทยยาวที่ไม่มีช่องว่างเลย: ตัดเป็นคำ
            words = word_tokenize(phrase, engine="newmm", keep_whitespace=False)
            for j, word in enumerate(words):
                word_sep = sep if j == 0 else ""
                while len(word) > max_chars:  # คำยาวผิดปกติ (เช่น URL) ตัดตรงๆ
                    units.append((word_sep, word[:max_chars]))
                    word, word_sep = word[max_chars:], ""
                if word:
                    units.append((word_sep, word))
    return units


def _join(units: list[tuple[str, str]]) -> str:
    return "".join((sep if i else "") + piece for i, (sep, piece) in enumerate(units))


def split_text(text: str, max_chars: int, overlap: int) -> list[str]:
    """รวมชิ้นเป็น chunk ยาวไม่เกิน max_chars และให้ chunk ถัดไปเริ่มด้วยท้าย chunk ก่อนหน้าประมาณ overlap ตัวอักษร."""
    chunks: list[str] = []
    current: list[tuple[str, str]] = []
    for sep, piece in _units(text, max_chars):
        candidate = current + [(sep, piece)]
        if current and len(_join(candidate)) > max_chars:
            chunks.append(_join(current))
            tail: list[tuple[str, str]] = []
            for unit in reversed(current):
                if len(_join([unit] + tail)) > overlap:
                    break
                tail.insert(0, unit)
            current = tail
            if current and len(_join(current + [(sep, piece)])) > max_chars:
                current = []
        current.append((sep, piece))
    if current:
        chunks.append(_join(current))
    return chunks


def to_tokens(text: str) -> str:
    words = word_tokenize(text.lower(), engine="newmm", keep_whitespace=False)
    return " ".join(w for w in words if w.strip())


def _heading_offsets(text: str, page: PageText) -> list[tuple[int, int, str]]:
    """ตำแหน่ง (offset ใน text, ระดับ, หัวข้อ) ของหัวข้อแต่ละอัน หาจากต้นบรรทัดตามลำดับ"""
    offsets: list[tuple[int, int, str]] = []
    starts: list[int] = []
    position = 0
    lines = text.split("\n")
    for line in lines:
        starts.append(position)
        position += len(line) + 1
    i = 0
    for heading in page.headings:
        wanted = clean_text(heading.text)
        j = next((k for k in range(i, len(lines)) if wanted and lines[k].startswith(wanted)), None)
        if j is None:  # หาไม่เจอ (ข้อความไม่ตรงกัน) ข้ามหัวข้อนี้ไป
            continue
        offsets.append((starts[j], heading.level, wanted))
        i = j + 1
    return offsets


class _Context:
    """หัวข้อที่ครอบตำแหน่งปัจจุบันอยู่ แยกตามระดับ (ระดับบนเปลี่ยนแล้วระดับล่างหมดไป)"""

    def __init__(self) -> None:
        self.levels: dict[int, str] = {}

    def enter(self, level: int, heading: str) -> None:
        self.levels = {k: v for k, v in self.levels.items() if k < level}
        self.levels[level] = heading

    def prefix_for(self, chunk: str) -> str:
        head = chunk[:_HEADING_SEEN]
        missing = [h for level, h in sorted(self.levels.items()) if level >= PREFIX_MIN_LEVEL and h not in head]
        return f"{CONTEXT_LABEL}{' › '.join(missing)}\n" if missing else ""


def chunk_pages(pages: list[PageText], max_chars: int, overlap: int) -> list[Chunk]:
    result: list[Chunk] = []
    context = _Context()
    for page in pages:
        text = clean_text(page.text)
        headings = _heading_offsets(text, page)
        cursor = 0
        for piece in split_text(text, max_chars, overlap):
            start = text.find(piece, cursor)
            if start < 0:
                start = cursor
            cursor = start + 1
            while headings and headings[0][0] < start + _HEADING_AT_START:
                _, level, heading = headings.pop(0)
                context.enter(level, heading)
            if len(piece.replace(" ", "")) < _MIN_CHUNK_CHARS:
                continue
            chunk_text = context.prefix_for(piece) + piece
            result.append(Chunk(index=len(result), page=page.page, text=chunk_text, tokens=to_tokens(chunk_text)))
        for _, level, heading in headings:  # หัวข้อท้ายหน้ามีผลกับหน้าถัดไป
            context.enter(level, heading)
    return result


def empty_pages(pages: list[PageText]) -> list[int]:
    """หน้าที่แทบไม่มีข้อความ มักเป็นหน้าสแกน ต้องใช้ OCR."""
    return [p.page for p in pages if len(clean_text(p.text).replace(" ", "")) < 20]
