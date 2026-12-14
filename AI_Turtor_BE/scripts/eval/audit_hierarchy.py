"""Read-only Elasticsearch hierarchy audit. Never fetches document text or writes to an index."""
import argparse
import json
import re
import sys
import unicodedata
import urllib.parse
import urllib.request
from collections import Counter, defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from evalkit.backend import check_host

FIELDS = ("courseId", "materialId", "documentId", "chapterId", "chapterTitle",
          "sectionId", "sectionTitle", "nodeType", "chunkId", "pageNumber", "sourceType")


def heading_key(title):
    folded = unicodedata.normalize("NFKD", title or "")
    folded = "".join(char for char in folded if not unicodedata.combining(char)).casefold()
    return " ".join(re.findall(r"\w+", folded, re.UNICODE))


def audit_sources(sources):
    counts = Counter()
    courses = defaultdict(Counter)
    headings = defaultdict(set)
    for source in sources:
        if str(source.get("chunkId") or "").endswith("-vi") or str(source.get("nodeType") or "").upper() == "SECTION":
            counts["skipped_translation_or_parent_node"] += 1
            continue
        if str(source.get("sourceType") or "").upper() in ("GOLD_QA", "KNOWLEDGE_CANDIDATE"):
            counts["skipped_approved_knowledge"] += 1
            continue
        counts["chunks"] += 1
        course = str(source.get("courseId") or "").strip()
        material = str(source.get("materialId") or source.get("documentId") or "").strip()
        chapter_id = str(source.get("chapterId") or "").strip()
        section_id = str(source.get("sectionId") or "").strip()
        if not course or not material:
            counts["missing_course_or_document_id"] += 1
        if not chapter_id:
            counts["missing_chapter_id"] += 1
        if source.get("sectionTitle") and not section_id:
            counts["section_title_without_id"] += 1
        if not source.get("pageNumber"):
            counts["missing_exact_page"] += 1
        courses[course or "(missing)"]["chunks"] += 1
        if material and chapter_id and source.get("chapterTitle"):
            headings[(course, "chapter", heading_key(source["chapterTitle"]))].add(
                (material, chapter_id))
        if material and source.get("sectionTitle"):
            headings[(course, "section", heading_key(source["sectionTitle"]))].add(
                (material, chapter_id, section_id or "(missing)"))
    collisions = [(course, kind, title, len(identities))
                  for (course, kind, title), identities in headings.items()
                  if title and len(identities) > 1]
    collisions.sort()
    return {"counts": dict(counts), "courses": {key: dict(value) for key, value in sorted(courses.items())},
            "ambiguous_heading_keys": len(collisions),
            "collision_examples": [{"course_id": course, "kind": kind,
                                    "normalized_title": title, "source_identities": count}
                                   for course, kind, title, count in collisions[:20]]}


def _post(url, body):
    request = urllib.request.Request(url, json.dumps(body).encode("utf-8"),
                                     {"Content-Type": "application/json"}, method="POST")
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def indexed_sources(base_url, index, max_docs):
    base = base_url.rstrip("/")
    response = _post(f"{base}/{index}/_search?scroll=1m", {
        "size": 500, "sort": ["_doc"], "_source": list(FIELDS), "query": {"match_all": {}}})
    seen = 0
    while True:
        hits = response.get("hits", {}).get("hits", [])
        if not hits:
            break
        for hit in hits:
            if seen >= max_docs:
                raise RuntimeError(f"audit stopped at max_docs={max_docs}; increase it for a complete report")
            seen += 1
            yield hit.get("_source") or {}
        response = _post(f"{base}/_search/scroll", {"scroll": "1m", "scroll_id": response["_scroll_id"]})


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base-url", default="http://localhost:9200")
    parser.add_argument("--index", required=True)
    parser.add_argument("--max-docs", type=int, default=100_000)
    args = parser.parse_args(argv)
    check_host(args.base_url, ("host.docker.internal",))
    if not re.fullmatch(r"[A-Za-z0-9_.-]+", args.index) or args.max_docs < 1:
        parser.error("index must be a literal name and max-docs must be positive")
    print(json.dumps(audit_sources(indexed_sources(args.base_url, args.index, args.max_docs)),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
