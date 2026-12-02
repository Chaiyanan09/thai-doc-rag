import pymupdf

from app.pdf_reader import Heading, _Block, _paragraphs, _render, read_pdf


def line(x0: float, y0: float, x1: float, text: str) -> _Block:
    """block 1 บรรทัด สูง 14 จุด (แบบ PDF ที่ export จาก Chrome ซึ่งเก็บ 1 บรรทัดเป็น 1 block)"""
    return _Block(x0, y0, x1, y0 + 14, text, 1)


def test_wrapped_lines_are_joined_back_into_one_paragraph():
    blocks = [
        line(92, 100, 520, "ข้อ 16 นักศึกษาต้องชำระค่ารักษาสภาพนักศึกษาภาคการ"),  # บรรทัดแรกย่อหน้าเข้าไป ยาวเต็ม
        line(68, 119, 500, "ศึกษาละ 1,000 บาท ภายในสองสัปดาห์แรก"),  # ต่อที่ขอบซ้าย
        line(92, 140, 300, "ข้อ 17 ระยะเวลาที่ลาพัก"),  # ย่อหน้าเข้าไป = ย่อหน้าใหม่
    ]

    assert _paragraphs(blocks) == [
        "ข้อ 16 นักศึกษาต้องชำระค่ารักษาสภาพนักศึกษาภาคการศึกษาละ 1,000 บาท ภายในสองสัปดาห์แรก",
        "ข้อ 17 ระยะเวลาที่ลาพัก",
    ]


def test_short_line_ends_paragraph_and_table_cells_stay_on_one_row():
    blocks = [
        line(68, 100, 200, "(5) ลาออก"),  # บรรทัดสั้น = จบย่อหน้า
        line(68, 119, 520, "ข้อ 23 นักศึกษาที่ทุจริตในการสอบ"),
        line(68, 160, 90, "A"),  # ห่างเกินหนึ่งบรรทัด = ย่อหน้าใหม่
        line(150, 160, 200, "ดีเยี่ยม"),  # บรรทัดเดียวกัน = ช่องในตาราง
        line(300, 160, 320, "4.0"),
    ]

    assert _paragraphs(blocks) == ["(5) ลาออก", "ข้อ 23 นักศึกษาที่ทุจริตในการสอบ", "A ดีเยี่ยม 4.0"]


# ---------- หัวข้อจากตัวหนา และตาราง (สร้าง PDF ด้วยฟอนต์ในตัวของ PyMuPDF: helv = ปกติ, hebo = ตัวหนา) ----------


def write(page, y: float, text: str, bold: bool = False) -> None:
    page.insert_text((72, y), text, fontname="hebo" if bold else "helv", fontsize=11)


def test_bold_line_is_a_heading_and_starts_a_new_paragraph():
    doc = pymupdf.open()
    page = doc.new_page()
    write(page, 100, "Applicants must hold a high school diploma.")
    write(page, 116, "Navigation Science", bold=True)
    write(page, 132, "1. Male applicants only")
    write(page, 148, "2. No tattoos")

    [result] = read_pdf(doc.tobytes())

    assert result.headings == [Heading("Navigation Science", 3)]
    assert "\nNavigation Science\n" in f"\n{result.text}\n"


def test_numbered_section_heading_is_level_one():
    doc = pymupdf.open()
    page = doc.new_page()
    write(page, 100, "6. Application fee", bold=True)
    write(page, 116, "The fee is 200 baht.")

    [result] = read_pdf(doc.tobytes())

    assert result.headings == [Heading("6. Application fee", 1)]


def test_table_rows_are_written_with_column_names():
    doc = pymupdf.open()
    page = doc.new_page()
    xs, ys = [72, 172, 352, 452], [100, 122, 144, 166]
    for x in xs:
        page.draw_line((x, ys[0]), (x, ys[-1]))
    for y in ys:
        page.draw_line((xs[0], y), (xs[-1], y))
    cells = [["Code", "Program", "Min GPA"], ["T14", "Electrical", "3.25"], ["T17", "Industrial", "2.75"]]
    for r, row in enumerate(cells):
        for c, text in enumerate(row):
            page.insert_text((xs[c] + 4, ys[r] + 15), text, fontname="helv", fontsize=10)

    [result] = read_pdf(doc.tobytes())

    lines = result.text.split("\n")
    assert "Code: T14 | Program: Electrical | Min GPA: 3.25" in lines
    assert "Code: T17 | Program: Industrial | Min GPA: 2.75" in lines


def test_tables_and_headings_can_be_switched_off():
    doc = pymupdf.open()
    page = doc.new_page()
    write(page, 100, "Navigation Science", bold=True)
    write(page, 116, "1. Male applicants only")

    [result] = read_pdf(doc.tobytes(), tables=False, headings=False)

    assert result.headings == []
    assert "Navigation Science" in result.text


def test_sub_columns_under_one_header_are_grouped():
    values = [
        ((0, 0, 1, 1), ("Code",), "T14"),
        ((0, 0, 1, 1), ("Weight (%)", "GPAX"), "35"),
        ((0, 0, 1, 1), ("Weight (%)", "Portfolio"), "35"),
        ((0, 0, 1, 1), ("Weight (%)", "Interview"), "30"),
        ((0, 0, 1, 1), ("Seats",), "40"),
    ]
    assert _render(values) == ["Code: T14", "Weight (%): GPAX 35, Portfolio 35, Interview 30", "Seats: 40"]
