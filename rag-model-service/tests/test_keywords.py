from app.chunker import to_tokens
from app.keywords import query_keywords


def test_question_words_and_particles_are_dropped():
    assert query_keywords("ค่าหอพักเท่าไหร่ครับ") == ["ค่า", "หอพัก"]


def test_meaningful_words_that_pythainlp_lists_as_stopwords_are_kept():
    assert "รับ" in query_keywords("สาขาการขนส่งทางทะเลรับกี่คน")
    assert "นาน" in query_keywords("หลักสูตร 4 ปี เรียนได้นานสุดกี่ปี")


def test_keywords_are_unique_lowercase_and_match_chunk_tokens():
    keywords = query_keywords("GPAX ขั้นต่ำ ของสาขานี้ GPAX")
    assert keywords == ["gpax", "ขั้นต่ำ", "สาขา"]
    chunk_tokens = to_tokens("คณะ/สาขาวิชา: วิทยาการคอมพิวเตอร์ | GPAX ขั้นต่ำ: 3.25").split(" ")
    assert "gpax" in chunk_tokens and "ขั้นต่ำ" in chunk_tokens


def test_punctuation_only_tokens_are_dropped():
    assert query_keywords("??? ...") == []
