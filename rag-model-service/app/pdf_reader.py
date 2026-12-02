"""อ่านข้อความจาก PDF ทีละหน้าด้วย PyMuPDF แล้วต่อบรรทัดกลับเป็นย่อหน้า.

นอกจากข้อความแล้วยังเก็บโครงสร้าง 2 อย่างที่ช่วยให้ค้นเจอแม่นขึ้น
- หัวข้อ: บรรทัดที่ขึ้นต้นด้วยตัวหนา เช่น "สาขาวิชาวิทยาศาสตร์การเดินเรือ" หรือ "ข้อ 12 การลงทะเบียนเรียน"
  chunker ใช้แปะหัวข้อให้ chunk ที่อยู่กลางหัวข้อหรือต่อจากหน้าก่อน
- ตาราง: อ่านทีละแถวแล้วเขียนเป็น "ชื่อคอลัมน์: ค่า" เพราะถ้าดึงเป็นข้อความธรรมดา
  ตัวเลขจะเรียงกันโดยไม่มีหัวคอลัมน์ (เช่น "3.25 35 35 30 40") จนไม่รู้ว่าตัวไหนคืออะไร
"""

import re
from collections.abc import Iterable
from dataclasses import dataclass, field
from functools import reduce

import pymupdf

_THAI = re.compile(r"[฀-๿]")
_LETTER = re.compile(r"[A-Za-zก-ฮ]")
_DIGIT = re.compile(r"\d")
_SPACES = re.compile(r"\s+")
# ตัวหนาแค่เลขข้อ เช่น "ข้อ 12" แล้วชื่อหัวข้อเป็นตัวปกติ ("ข้อ 12 การลงทะเบียนเรียน"): ใช้ทั้งบรรทัดเป็นหัวข้อ
_NUMBER_ONLY = re.compile(r"^(ข้อ|หมวด(ที่)?|บทที่|ส่วนที่)\s*\d+$")
# สระบน/ล่างและวรรณยุกต์ที่ไม่ได้ตามหลังตัวอักษรไทย (หลุดมาจากช่องข้างๆ ตอนตัดข้อความตามกรอบช่องตาราง)
_STRAY_MARKS = re.compile(r"(?<![ก-ฮะ-ฺเ-๎])[ัิ-ฺ็-๎]+")

MAX_HEADING_LINE = 120  # บรรทัดที่ยาวกว่านี้ถือเป็นเนื้อความ แม้ขึ้นต้นด้วยตัวหนา
MAX_HEADING_CHARS = 80
MAX_FILLED_CELL = 40  # ช่องที่ผสานหลายแถวจะเติมค่าให้ทุกแถวเฉพาะค่าสั้นๆ (เช่น "ภาคปกติ") ไม่ใช่คำอธิบายยาว


# ระดับหัวข้อ: 1 = หัวข้อหลัก (ข้อ 12, หมวด 3, "6. การรับสมัคร", ชื่อตาราง) 2 = กลุ่ม (คณะ..., แถวหัวกลุ่มในตาราง)
# 3 = หัวข้ออื่น (เช่น สาขาวิชา...) หัวข้อระดับบนเริ่มใหม่เมื่อไหร่ หัวข้อระดับล่างที่ค้างอยู่ก็หมดไป
_LEVEL_1 = re.compile(r"^(\d{1,2}\.(?!\d)|ข้อ\s*\d|หมวด|บทที่|ส่วนที่|ภาคผนวก)")
_LEVEL_2 = re.compile(r"^คณะ(?!กรรมการ)")


def heading_level(text: str) -> int:
    return 1 if _LEVEL_1.match(text) else 2 if _LEVEL_2.match(text) else 3


@dataclass
class Heading:
    text: str  # อยู่ต้นบรรทัดหนึ่งใน PageText.text
    level: int


@dataclass
class PageText:
    page: int  # เลขหน้าเริ่มที่ 1
    text: str
    headings: list[Heading] = field(default_factory=list)  # หัวข้อในหน้านี้ เรียงตามลำดับใน text


@dataclass
class _Block:
    x0: float
    y0: float
    x1: float
    y1: float
    text: str
    line_count: int
    heading: str | None = None  # บรรทัดแรกของ block ขึ้นต้นด้วยหัวข้อนี้
    standalone: bool = False  # ทั้ง block เป็นหัวข้อ (ตัวหนาทั้งบรรทัด) ห้ามต่อกับ block ถัดไป
    table_lines: list[str] | None = None  # block นี้คือตาราง: แต่ละแถวเป็นย่อหน้าหนึ่ง
    table_headings: list[Heading] = field(default_factory=list)  # ชื่อตารางและแถวหัวกลุ่ม

    @property
    def line_height(self) -> float:
        return max((self.y1 - self.y0) / self.line_count, 1.0)


class PdfReadError(ValueError):
    pass


def _norm(text: str) -> str:
    return _SPACES.sub(" ", text).strip()


def _join(left: str, right: str) -> str:
    """ต่อข้อความ 2 ท่อน: ถ้ารอยต่อเป็นตัวอักษรไทยทั้งสองฝั่งให้ต่อติดกัน (ภาษาไทยไม่เว้นวรรคระหว่างคำ)
    ไม่อย่างนั้นคั่นด้วยช่องว่าง"""
    if left and right and _THAI.match(left[-1]) and _THAI.match(right[0]):
        return left + right
    return f"{left} {right}" if left else right


def _is_bold(span: dict) -> bool:
    return bool(span["flags"] & 16) or "bold" in span["font"].lower()


def _dict_lines(page: pymupdf.Page) -> dict[str, list[tuple[tuple, tuple[str, bool] | None]]]:
    """ข้อความบรรทัด -> [(กรอบของบรรทัด, หัวข้อ)] จากโหมด "dict"

    หัวข้อ = (ส่วนที่เป็นตัวหนาตอนต้นบรรทัด, ตัวหนาทั้งบรรทัดไหม) หรือ None ถ้าไม่ได้ขึ้นต้นด้วยตัวหนา
    ใช้โหมด dict ดูแค่ตำแหน่งกับตัวหนา ส่วนข้อความจริงยังเอาจากโหมด "blocks" (ดู _blocks)
    จับคู่กันด้วยข้อความของบรรทัด ถ้าสองโหมดได้ข้อความไม่ตรงกัน บรรทัดนั้นก็แค่ไม่มีข้อมูลเพิ่ม
    """
    info: dict[str, list[tuple[tuple, tuple[str, bool] | None]]] = {}
    for block in page.get_text("dict", sort=True)["blocks"]:
        if block["type"] != 0:
            continue
        for line in block["lines"]:
            text = _norm("".join(s["text"] for s in line["spans"]))
            if not text:
                continue
            heading = None
            if len(text) <= MAX_HEADING_LINE:
                lead = []
                for span in line["spans"]:
                    if span["text"].strip() and not _is_bold(span):
                        break
                    lead.append(span["text"])
                lead_text = _norm("".join(lead)).rstrip(" :")
                if _NUMBER_ONLY.match(lead_text):
                    heading = (text[:MAX_HEADING_CHARS], False)
                elif len(_LETTER.findall(lead_text)) >= 2:
                    heading = (lead_text[:MAX_HEADING_CHARS], lead_text == text)
            info.setdefault(text, []).append((tuple(line["bbox"]), heading))
    return info


def _blocks(page: pymupdf.Page, skip: list[pymupdf.Rect], headings: bool = True) -> list[_Block]:
    """กลุ่มข้อความในหน้า เรียงจากบนลงล่าง (ไม่รวมข้อความในตาราง ซึ่งอ่านแยกใน _tables)

    ใช้โหมด "blocks" เพราะโหมด "dict" ของ PyMuPDF ทำสระบน/ล่างตัวสุดท้ายของบรรทัดหายในบาง PDF
    (เช่น "ปกติ" เหลือ "ปกต") ใน block เดียวกันอาจมีหลายย่อหน้า จึงตัดใหม่ตรงบรรทัดที่เป็นหัวข้อ
    """
    info = _dict_lines(page) if headings else {}
    result: list[_Block] = []
    for x0, y0, x1, y1, text, _, block_type in page.get_text("blocks", sort=True):
        if block_type != 0:  # 1 = รูปภาพ
            continue
        lines = [line.strip() for line in text.split("\n") if line.strip()]
        if not lines:
            continue
        line_height = (y1 - y0) / len(lines)

        # หาตำแหน่งและตัวหนาของแต่ละบรรทัดจากโหมด dict (ไม่เจอก็ประมาณตำแหน่งจากสัดส่วน)
        # บรรทัดที่อยู่ในกรอบตารางตัดทิ้ง เพราะอ่านแยกใน _tables แล้ว
        placed: list[tuple[str, float, float, tuple[str, bool] | None]] = []
        for i, line in enumerate(lines):
            matches = info.get(_norm(line))
            if matches:
                (lx0, ly0, lx1, ly1), heading = matches.pop(0)
            else:
                lx0, ly0, lx1, ly1, heading = x0, y0 + i * line_height, x1, y0 + (i + 1) * line_height, None
            center = pymupdf.Point((lx0 + lx1) / 2, (ly0 + ly1) / 2)
            if not any(rect.contains(center) for rect in skip):
                placed.append((line, ly0, ly1, heading))

        # แบ่งบรรทัดเป็นกลุ่ม: หัวข้อเริ่มกลุ่มใหม่ หัวข้อที่หนาทั้งบรรทัดเป็นกลุ่มของตัวเอง
        groups: list[list] = []  # [บรรทัด, บน, ล่าง, หัวข้อ, หัวข้อทั้งบรรทัด]
        for line, top, bottom, heading in placed:
            if heading:
                groups.append([[line], top, bottom, heading[0], heading[1]])
            elif groups and not groups[-1][4]:
                groups[-1][0].append(line)
                groups[-1][2] = max(groups[-1][2], bottom)
            else:
                groups.append([[line], top, bottom, None, False])

        for group_lines, top, bottom, heading, whole in groups:
            result.append(_Block(x0, top, x1, bottom, reduce(_join, group_lines), len(group_lines), heading, whole))
    return result


# ---------- ตาราง ----------


def _cell_text(words: list[tuple], bbox) -> str:
    """ข้อความในช่องตาราง: คำที่จุดกึ่งกลางอยู่ในกรอบช่อง

    ไม่ใช้ตัวดึงข้อความของ find_tables เพราะเรียงสระ/จุดทศนิยมภาษาไทยผิด (เช่น "2.75" เป็น "275 .")
    และไม่ตัดข้อความตามกรอบช่องตรงๆ เพราะช่องที่ผสานหลายแถวแต่ไม่มีเส้นแบ่ง ตัวอักษรจะถูกตัดครึ่ง
    (สระบนไปอยู่แถวหนึ่ง พยัญชนะไปอยู่อีกแถว)
    """
    x0, y0, x1, y1 = bbox
    lines: dict[tuple[int, int], list[str]] = {}
    for wx0, wy0, wx1, wy1, word, block_no, line_no, _ in words:
        if x0 <= (wx0 + wx1) / 2 <= x1 and y0 <= (wy0 + wy1) / 2 <= y1:
            lines.setdefault((block_no, line_no), []).append(word)
    text = reduce(_join, (" ".join(ws) for ws in lines.values()), "")
    return _STRAY_MARKS.sub("", text).strip()


def _mostly_text(cells: Iterable[str]) -> bool:
    """แถวที่ดูเป็นหัวตาราง: มีข้อความอย่างน้อย 2 ช่อง และช่องที่มีตัวเลขไม่เกิน 1 ใน 4"""
    filled = [c for c in cells if c]
    return len(filled) >= 2 and sum(1 for c in filled if _DIGIT.search(c)) * 4 <= len(filled)


def _overlap(a: tuple[float, float], b: tuple[float, float]) -> float:
    return max(0.0, min(a[1], b[1]) - max(a[0], b[0]))


def _table_lines(page: pymupdf.Page, table) -> tuple[list[str], list[Heading]] | None:
    """แปลงตารางเป็นบรรทัดละแถว "ชื่อคอลัมน์: ค่า | ..." พร้อมหัวข้อ (ชื่อตาราง, แถวหัวกลุ่ม)
    คืน None ถ้าไม่ใช่ตารางที่ใช้ได้"""
    if table.row_count < 2 or table.col_count < 2:
        return None
    words = page.get_text("words", sort=True)
    rows = [
        (row.bbox, [(cell, _cell_text(words, cell) if cell else None) for cell in row.cells]) for row in table.rows
    ]

    lines: list[str] = []
    headings: list[Heading] = []
    # แถวชื่อตาราง: มีข้อความช่องเดียวและผสานเต็มแถว
    while rows:
        texts = [t for _, t in rows[0][1] if t]
        merged = sum(1 for cell, _ in rows[0][1] if cell is None)
        if len(texts) == 1 and merged * 2 >= len(rows[0][1]):
            lines.append(texts[0])
            headings.append(Heading(texts[0][:MAX_HEADING_CHARS], 1))
            rows.pop(0)
        else:
            break

    # หัวตาราง: แถวแรกถ้าเป็นข้อความเกือบทั้งแถว ต่อด้วยแถวหัวย่อยใต้ช่องที่ผสานกัน
    # หรือแถวที่มีข้อความช่องเดียว (หัวคอลัมน์ที่ขึ้นบรรทัดใหม่) รวมไม่เกิน 3 แถว
    header_rows: list[list[tuple[tuple, str]]] = []  # ช่องที่ผสาน (None) ตัดทิ้ง เพราะกรอบของช่องที่ผสานคลุมให้แล้ว
    previous = None
    while rows and len(header_rows) < 3:
        cells = rows[0][1]
        texts = [t or "" for _, t in cells]
        if previous is None:
            ok = _mostly_text(texts)
        else:
            under_merged = any(t and i < len(previous) and previous[i][0] is None for i, t in enumerate(texts))
            single = sum(1 for t in texts if t) == 1
            ok = not any(_DIGIT.search(t) for t in texts) and (under_merged or single or _mostly_text(texts))
        if not ok:
            break
        header_rows.append([(cell, text or "") for cell, text in cells if cell is not None])
        previous = cells
        rows.pop(0)
    if header_rows and not rows:  # มีแต่หัว ไม่มีข้อมูล
        return None

    def column_name(cell) -> tuple[str, ...]:
        parts: list[str] = []
        width = max(cell[2] - cell[0], 1.0)
        for spans in header_rows:
            best = max(spans, key=lambda s: _overlap((cell[0], cell[2]), (s[0][0], s[0][2])), default=None)
            covers = best and _overlap((cell[0], cell[2]), (best[0][0], best[0][2])) >= width * 0.3
            if covers and best[1] and best[1] not in parts:
                parts.append(best[1])
        return tuple(parts)

    table_width = max(table.bbox[2] - table.bbox[0], 1.0)
    # ช่องที่ผสานหลายแถว (None) เติมค่าจากช่องด้านบนที่สูงลงมาถึงแถวนี้ เพื่อให้แต่ละแถวอ่านเข้าใจได้ในตัวเอง
    # เติมเฉพาะช่องที่ find_tables บอกว่าผสานจริงเท่านั้น ไม่เดาจากแถวข้างเคียง
    # (ใส่ค่าผิดแถว เช่น เอาเกณฑ์ของสาขาหนึ่งไปติดอีกสาขา แย่กว่าปล่อยแถวนั้นไม่มีชื่อสาขา)
    above: dict[int, tuple[tuple, str]] = {}
    section = ""
    for row_bbox, cells in rows:
        values: list[tuple[tuple, tuple[str, ...], str]] = []  # (กรอบช่อง, ชื่อคอลัมน์, ค่า)
        first_merged = False  # ช่องแรกที่มีค่าผสานไปทางขวา (ช่องถัดไปเป็น None)
        for i, (cell, text) in enumerate(cells):
            if cell is None:
                source = above.get(i)
                if not (source and source[0][3] >= row_bbox[3] - 1 and len(source[1]) <= MAX_FILLED_CELL):
                    continue
                cell, text = source
            else:
                above[i] = (cell, text or "")
                if text and not values:
                    first_merged = i + 1 < len(cells) and cells[i + 1][0] is None
            if text:
                values.append((cell, column_name(cell) if header_rows else (), text))
        if not values:
            continue
        # แถวหัวกลุ่ม เช่น "คณะวิศวกรรมศาสตร์ ศรีราชา" ที่ผสานกว้างเกินครึ่งตาราง (หรือตารางไม่มีหัว
        # แต่แถวนี้มีข้อความช่องเดียว): ใช้นำหน้าแถวถัดๆ ไป
        first_cell, _, first_text = values[0]
        if header_rows:
            is_section = first_merged and (first_cell[2] - first_cell[0]) >= table_width * 0.5
        else:
            is_section = len(values) == 1
        if is_section and _LETTER.search(first_text):
            section = first_text
            lines.append(" | ".join([section, *_render(values[1:])]))
            headings.append(Heading(section[:MAX_HEADING_CHARS], 2))
            continue
        lines.append(" | ".join([section, *_render(values)] if section else _render(values)))
    return (lines, headings) if lines else None


def _render(values: list[tuple[tuple, tuple[str, ...], str]]) -> list[str]:
    """ค่าในแถวเป็นข้อความ "ชื่อคอลัมน์: ค่า" คอลัมน์ย่อยใต้หัวเดียวกันรวมเป็น "หัว: ย่อย ค่า, ย่อย ค่า"
    เช่น "สัดส่วนเกณฑ์การพิจารณา (ค่าร้อยละ): GPAX 35, TCASFolio 35, สัมภาษณ์ 30"
    """
    out: list[str] = []
    group: tuple[str, ...] | None = None
    for _, name, value in values:
        if len(name) >= 2 and name[:-1] == group:
            out[-1] += f", {name[-1]} {value}"
        elif len(name) >= 2:
            group = name[:-1]
            out.append(f"{' – '.join(group)}: {name[-1]} {value}")
        else:
            group = None
            out.append(f"{name[0]}: {value}" if name else value)
    return out


def _tables(page: pymupdf.Page) -> list[_Block]:
    try:
        found = page.find_tables().tables
    except Exception:  # หาตารางไม่สำเร็จก็อ่านแบบข้อความธรรมดาไป
        return []
    result = []
    for table in found:
        found_rows = _table_lines(page, table)
        if found_rows:
            lines, headings = found_rows
            x0, y0, x1, y1 = table.bbox
            result.append(_Block(x0, y0, x1, y1, "", len(lines), table_lines=lines, table_headings=headings))
    return result


# ---------- ย่อหน้า ----------


def _in_order(blocks: list[_Block]) -> list[_Block]:
    """block ข้อความตามลำดับเดิม แล้วแทรกตารางตามตำแหน่งแนวตั้ง"""
    ordered = [b for b in blocks if b.table_lines is None]
    for table in (b for b in blocks if b.table_lines is not None):
        at = next((i for i, b in enumerate(ordered) if b.y0 >= table.y0), len(ordered))
        ordered.insert(at, table)
    return ordered


def _paragraphs(blocks: list[_Block]) -> list[str]:
    """ต่อบรรทัดที่ถูกตัดเพราะความกว้างหน้ากระดาษกลับเป็นย่อหน้าเดียว

    PDF หลายแบบ (เช่น ที่ export จาก Chrome) เก็บ 1 บรรทัดเป็น 1 block
    จึงต่อ block บรรทัดเดียวเข้ากับ block ถัดไปเมื่อ
    - บรรทัดก่อนหน้ายาวเกิน 70% ของความกว้าง (ถ้าสั้นแปลว่าจบย่อหน้าแล้ว)
    - บรรทัดถัดไปเริ่มที่ขอบซ้าย (ถ้าย่อหน้าเข้าไปแปลว่าขึ้นย่อหน้าใหม่)
    - ไม่มีบรรทัดว่างคั่น (ถ้าห่างเกินหนึ่งบรรทัดแปลว่าเว้นย่อหน้า)
    block ที่อยู่บรรทัดเดียวกัน (เช่น ช่องในตาราง) ต่อกันด้วยช่องว่าง
    หัวข้อขึ้นย่อหน้าใหม่เสมอ และตารางเป็นย่อหน้าละแถว
    """
    text_blocks = [b for b in blocks if b.table_lines is None]
    if not blocks:
        return []
    left = min((b.x0 for b in text_blocks), default=0.0)
    width = max(max((b.x1 for b in text_blocks), default=1.0) - left, 1.0)

    paragraphs: list[str] = []
    current: str | None = None
    prev: _Block | None = None
    for block in _in_order(blocks):
        if block.table_lines is not None:
            if current is not None:
                paragraphs.append(current)
            paragraphs.extend(block.table_lines)
            current, prev = None, None
            continue
        if current is None or prev is None:
            current, prev = block.text, block
            continue
        new_paragraph = block.heading is not None or prev.standalone
        same_row = (
            not new_paragraph and abs(block.y0 - prev.y0) < prev.line_height * 0.5 and block.x0 >= prev.x1 - 1
        )
        wrapped = (
            not new_paragraph
            and prev.line_count == 1
            and prev.x1 >= left + width * 0.7
            and block.x0 - left < block.line_height * 0.5
            and block.y0 - prev.y1 < prev.line_height
        )
        if same_row:
            current = f"{current} {block.text}"
        elif wrapped:
            current = _join(current, block.text)
        else:
            paragraphs.append(current)
            current = block.text
        prev = block
    if current is not None:
        paragraphs.append(current)
    return paragraphs


def read_page(page: pymupdf.Page, tables: bool = True, headings: bool = True) -> tuple[str, list[Heading]]:
    """ข้อความของหน้า + หัวข้อ ปิดการอ่านตาราง/หัวข้อได้ (ไว้เทียบผล หรือถ้าไฟล์ใหญ่มากแล้วอ่านช้า
    เพราะการหาตารางใช้เวลาราว 0.3 วินาทีต่อหน้า)"""
    found = _tables(page) if tables else []
    blocks = _blocks(page, [pymupdf.Rect(t.x0, t.y0, t.x1, t.y1) for t in found], headings) + found
    result: list[Heading] = []
    for block in _in_order(blocks):
        if block.table_lines is not None:
            result.extend(block.table_headings if headings else [])
        elif block.heading:
            result.append(Heading(block.heading, heading_level(block.heading)))
    return "\n".join(_paragraphs(blocks)), result


def read_pdf(data: bytes, tables: bool = True, headings: bool = True) -> list[PageText]:
    try:
        doc = pymupdf.open(stream=data, filetype="pdf")
    except Exception as exc:  # ไฟล์เสียหรือไม่ใช่ PDF
        raise PdfReadError("เปิดไฟล์ PDF ไม่ได้") from exc

    with doc:
        if doc.needs_pass:
            raise PdfReadError("PDF มีรหัสผ่าน กรุณาปลดรหัสก่อนอัปโหลด")

        pages: list[PageText] = []
        for number, page in enumerate(doc, start=1):
            text, found = read_page(page, tables, headings)
            pages.append(PageText(page=number, text=text, headings=found))
        return pages
