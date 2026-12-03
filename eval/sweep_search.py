"""เทียบวิธีค้นหลายแบบกับชุดคำถามพัฒนา โดยไม่ถาม LLM (ใช้เวลาไม่กี่นาที ไม่เปลืองโควตา Typhoon)

    py eval\\sweep_search.py

ส่งค่าการค้นไปกับ GET /api/search ทีละคำขอ (mode, keywordSlots, keywordWeight, rrfK) จึงไม่ต้องแก้ค่าตั้งหรือรีสตาร์ต backend
วัดแค่การค้น ผลการตอบต้องรัน run_eval.py แบบปกติด้วยค่าที่เลือกแล้ว
- Hit@k, MRR: ชิ้นจากหน้าที่ถูกอยู่ในอันดับต้นๆ ไหม (แบบเดียวกับ run_eval.py)
- มีคำตอบ@5: ชิ้นจากหน้าที่ถูกใน 5 อันดับแรกมีข้อมูลสำคัญ (must_include) ครบทุกรายการไหม เข้มกว่าดูแค่หน้า
  เพราะหน้าตารางมีหลายชิ้น เช่น k17 ได้ชิ้นหน้า 17 ที่เป็นรหัส M04/M07 ไม่ใช่ M02 ก็นับว่าเจอหน้าแล้ว
  ข้อที่ข้อมูลสำคัญอยู่หลายชิ้น (เช่น k07) จะไม่นับทุกวิธี จึงใช้เทียบระหว่างวิธีค้นได้ แต่ตัวเลขจะต่ำกว่า Hit@5

ไม่รวมชุด holdout เพราะห้ามใช้ชุดนั้นเลือกค่า ผลอยู่ใน eval/results/<วันเวลา>_sweep-search.md และ .json
"""

import argparse
import json
import sys
import urllib.parse
from datetime import datetime
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import run_eval as ev  # noqa: E402

SETS = ["questions.json", "questions-nu.json", "questions-ku.json"]
LIMIT = 5  # เท่ากับ CHAT_TOP_K ที่ส่งให้ LLM

CONFIGS = [
    ("vector", {"mode": "vector"}),
    ("rrf w0.5", {"mode": "rrf", "keywordWeight": 0.5}),
    ("hybrid slots1", {"mode": "hybrid", "keywordSlots": 1}),
    ("hybrid slots2", {"mode": "hybrid", "keywordSlots": 2}),
]
COLUMNS = [("hit1", "Hit@1"), ("hit3", "Hit@3"), ("hit5", "Hit@5"), ("mrr", "MRR"), ("fact5", "มีคำตอบ@5")]


def fact_rank(results: list[dict], q: dict) -> int | None:
    """อันดับแรกที่ชิ้นมาจากหน้าที่ถูกและมีข้อมูลสำคัญครบ"""
    for i, hit in enumerate(results, start=1):
        if hit["page"] in q["pages"] and ev.facts_ok(hit["content"], q.get("must_include", [])):
            return i
    return None


def measure(api: str, questions: list[dict], doc_ids: list[str], config: dict) -> dict:
    ranks, facts = {}, {}
    for q in questions:
        params = {"q": q["question"], "limit": LIMIT, "documentIds": doc_ids, **config}
        hits = ev.call(api, "/api/search?" + urllib.parse.urlencode(params, doseq=True))["results"]
        ranks[q["id"]] = ev.search_rank(hits, q["pages"])
        facts[q["id"]] = fact_rank(hits, q)
    return {**summarize(list(ranks.values()), list(facts.values())), "ranks": ranks, "fact_ranks": facts}


def summarize(ranks: list[int | None], facts: list[int | None]) -> dict:
    n = len(ranks)
    return {
        "hit1": round(100 * sum(1 for r in ranks if r == 1) / n, 1),
        "hit3": round(100 * sum(1 for r in ranks if r and r <= 3) / n, 1),
        "hit5": round(100 * sum(1 for r in ranks if r) / n, 1),
        "mrr": round(sum(1 / r for r in ranks if r) / n, 3),
        "fact5": round(100 * sum(1 for r in facts if r) / n, 1),
    }


def table(rows: dict[str, dict]) -> list[str]:
    return (["| วิธีค้น | " + " | ".join(title for _, title in COLUMNS) + " |", "|---" * (len(COLUMNS) + 1) + "|"]
            + [f"| {label} | " + " | ".join(str(m[key]) for key, _ in COLUMNS) + " |" for label, m in rows.items()])


def line(name: str, label: str, m: dict) -> str:
    return f"{name:<22} {label:<14} " + "  ".join(f"{title} {m[key]:>5}" for key, title in COLUMNS)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--api", default="http://localhost:8081")
    parser.add_argument("--upload", action="store_true", help="อัปโหลดเอกสารที่ยังไม่มีในระบบ (ดู run_eval.py)")
    args = parser.parse_args()

    results: dict[str, dict] = {}
    for name in SETS:
        data = json.loads((HERE / name).read_text(encoding="utf-8"))
        questions = [q for q in data["questions"] if q["pages"]]
        docs = ev.resolve_documents(args.api, [data["document"]], args.upload)
        doc_ids = [d["id"] for d in docs]
        results[name] = {}
        for label, config in CONFIGS:
            results[name][label] = measure(args.api, questions, doc_ids, config)
            print(line(name, label, results[name][label]))
        print()

    total = {label: summarize([r for by_config in results.values() for r in by_config[label]["ranks"].values()],
                              [r for by_config in results.values() for r in by_config[label]["fact_ranks"].values()])
             for label, _ in CONFIGS}
    count = sum(len(next(iter(by_config.values()))["ranks"]) for by_config in results.values())
    for label, m in total.items():
        print(line(f"รวม {count} ข้อ", label, m))

    lines = ["# เทียบวิธีค้น (ไม่ถาม LLM)", "", f"- เวลา: {datetime.now():%Y-%m-%d %H:%M}",
             f"- ค้น {LIMIT} อันดับ, slots = จำนวนช่องท้ายที่เป็นผลค้นแบบ keyword, rrf = รวมอันดับทุกช่อง",
             "- มีคำตอบ@5 = ชิ้นจากหน้าที่ถูกใน 5 อันดับแรกมีข้อมูลสำคัญครบ", "",
             f"## รวมทุกชุด ({count} ข้อ)", "", *table(total), ""]
    for name, by_config in results.items():
        lines += [f"## {name}", "", *table(by_config)]
        cell = {qid: [f"{m['ranks'][qid] or '-'}/{m['fact_ranks'][qid] or '-'}" for m in by_config.values()]
                for qid in next(iter(by_config.values()))["ranks"]}
        changed = [qid for qid, cells in cell.items() if len(set(cells)) > 1]
        if changed:
            lines += ["", "อันดับของ หน้าที่ถูก/ชิ้นที่มีคำตอบ (เฉพาะข้อที่ต่างกัน, - = ไม่อยู่ใน 5 อันดับแรก):", "",
                      "| ข้อ | " + " | ".join(by_config) + " |", "|---" * (len(by_config) + 1) + "|"]
            lines += [f"| {qid} | " + " | ".join(cell[qid]) + " |" for qid in changed]
        lines.append("")
    stem = f"{datetime.now():%Y%m%d-%H%M}_sweep-search"
    (HERE / "results").mkdir(exist_ok=True)
    (HERE / "results" / f"{stem}.json").write_text(json.dumps(results, ensure_ascii=False, indent=1), encoding="utf-8")
    (HERE / "results" / f"{stem}.md").write_text("\n".join(lines), encoding="utf-8")
    print(f"บันทึกผลที่ eval/results/{stem}.md")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
