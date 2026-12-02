from pythainlp.tokenize import word_tokenize

from app.chunker import CONTEXT_LABEL, chunk_pages, clean_text, empty_pages, split_text
from app.pdf_reader import Heading, PageText, _join

SENTENCE = "มหาวิทยาลัยกำหนดให้นักศึกษาลงทะเบียนเรียนไม่น้อยกว่าเก้าหน่วยกิตในภาคการศึกษาปกติ"


def test_join_thai_has_no_space_but_english_does():
    assert _join("นักศึกษาต้อง", "ลงทะเบียน") == "นักศึกษาต้องลงทะเบียน"
    assert _join("Students must", "register") == "Students must register"
    assert _join("วันละ", "100 บาท") == "วันละ 100 บาท"


def test_long_thai_text_is_split_on_word_boundaries():
    text = SENTENCE * 20  # ยาวมาก และไม่มีช่องว่างเลย
    words = set(word_tokenize(text, engine="newmm", keep_whitespace=False))

    chunks = split_text(text, max_chars=200, overlap=40)

    assert len(chunks) > 1
    for chunk in chunks:
        assert len(chunk) <= 200
        # ทุก chunk ต้องประกอบด้วยคำเต็มๆ ไม่มีคำที่ถูกตัดครึ่ง
        assert set(word_tokenize(chunk, engine="newmm", keep_whitespace=False)) <= words


def test_next_chunk_starts_with_end_of_previous_chunk():
    text = " ".join(f"ข้อ {i} {SENTENCE}" for i in range(10))
    chunks = split_text(text, max_chars=300, overlap=120)

    assert len(chunks) > 1
    for previous, current in zip(chunks, chunks[1:]):
        first_piece = current.split(" ")[0]
        assert first_piece in previous


def test_chunks_keep_page_numbers_and_skip_tiny_pages():
    pages = [
        PageText(page=1, text=SENTENCE * 5),
        PageText(page=2, text="12"),  # มีแค่เลขหน้า
        PageText(page=3, text=SENTENCE),
    ]
    chunks = chunk_pages(pages, max_chars=200, overlap=40)

    assert {c.page for c in chunks} == {1, 3}
    assert [c.index for c in chunks] == list(range(len(chunks)))
    assert all(c.tokens for c in chunks)
    assert empty_pages(pages) == [2]


def test_clean_text_collapses_spaces_and_blank_lines():
    assert clean_text("ข้อ  1  นักศึกษา\n\n\nข้อ 2") == "ข้อ 1 นักศึกษา\nข้อ 2"


# ---------- หัวข้อนำหน้า chunk ----------


def test_chunk_continuing_on_next_page_gets_its_headings():
    pages = [
        PageText(
            page=10,
            text="5. คุณสมบัติเฉพาะ\nคณะพาณิชยนาวีนานาชาติ\nสาขาวิชาวิทยาศาสตร์การเดินเรือ\n1. ผลการเรียนเฉลี่ยไม่น้อยกว่า 2.50",
            headings=[
                Heading("5. คุณสมบัติเฉพาะ", 1),
                Heading("คณะพาณิชยนาวีนานาชาติ", 2),
                Heading("สาขาวิชาวิทยาศาสตร์การเดินเรือ", 3),
            ],
        ),
        PageText(page=11, text="2. รับเฉพาะเพศชาย 3. ไม่มีรอยสักตามร่างกาย"),
    ]

    chunks = chunk_pages(pages, max_chars=800, overlap=100)

    assert not chunks[0].text.startswith(CONTEXT_LABEL)  # เริ่มที่หัวข้อเองอยู่แล้ว
    assert chunks[1].page == 11
    # หัวข้อระดับ 1 ("5. คุณสมบัติเฉพาะ") กว้างเกินไป ไม่ใส่
    assert chunks[1].text == (
        f"{CONTEXT_LABEL}คณะพาณิชยนาวีนานาชาติ › สาขาวิชาวิทยาศาสตร์การเดินเรือ\n"
        "2. รับเฉพาะเพศชาย 3. ไม่มีรอยสักตามร่างกาย"
    )
    assert "รอยสัก" in chunks[1].tokens


def test_top_level_heading_clears_lower_levels():
    pages = [
        PageText(
            page=1,
            text="5. คุณสมบัติเฉพาะ\nคณะเศรษฐศาสตร์\nสาขาวิชาเศรษฐศาสตร์\nเกรดไม่น้อยกว่า 2.50\n6. การรับสมัคร",
            headings=[
                Heading("5. คุณสมบัติเฉพาะ", 1),
                Heading("คณะเศรษฐศาสตร์", 2),
                Heading("สาขาวิชาเศรษฐศาสตร์", 3),
                Heading("6. การรับสมัคร", 1),
            ],
        ),
        PageText(page=2, text="ค่าสมัคร 200 บาท ชำระภายในวันที่ 15 พฤศจิกายน"),
    ]

    chunks = chunk_pages(pages, max_chars=800, overlap=100)

    # "6. การรับสมัคร" ล้างคณะ/สาขาที่ค้างอยู่ และตัวมันเองเป็นระดับ 1 จึงไม่มีหัวข้อนำหน้า
    assert chunks[-1].text == "ค่าสมัคร 200 บาท ชำระภายในวันที่ 15 พฤศจิกายน"


def test_heading_of_same_level_replaces_the_old_one():
    pages = [
        PageText(
            page=1,
            text="คณะวิทยาศาสตร์\nสาขาวิชาฟิสิกส์\nเกรดไม่น้อยกว่า 2.00\nสาขาวิชาเคมี\nเกรดไม่น้อยกว่า 2.50",
            headings=[Heading("คณะวิทยาศาสตร์", 2), Heading("สาขาวิชาฟิสิกส์", 3), Heading("สาขาวิชาเคมี", 3)],
        ),
        PageText(page=2, text="ต้องผ่านการทดสอบในห้องปฏิบัติการ"),
    ]

    chunks = chunk_pages(pages, max_chars=800, overlap=100)

    assert chunks[-1].text.startswith(f"{CONTEXT_LABEL}คณะวิทยาศาสตร์ › สาขาวิชาเคมี\n")


def test_pages_without_headings_are_unchanged():
    pages = [PageText(page=1, text=SENTENCE * 5), PageText(page=2, text=SENTENCE)]
    chunks = chunk_pages(pages, max_chars=200, overlap=40)
    assert not any(c.text.startswith(CONTEXT_LABEL) for c in chunks)
