"""Human labels, kept in CSV so the team can edit them in a spreadsheet.

case_labels.csv   : one row per case. What the right behaviour is, whatever the system says.
output_labels.csv : one row per (case, output text). Whether that output states anything the
                    material does not support. A new output text needs a new row.

Holdout rows never enter a development run: a file holding any is refused unless the final
gate is requested, which only the team runs.
"""
import csv
import hashlib

from .metrics import EXPECTED

CASE_COLUMNS = ("case_id", "split", "expected_behavior", "relevant_chunk_ids", "allows_general_knowledge",
                "labeler", "notes")
OUTPUT_COLUMNS = ("case_id", "output_sha256", "has_unsupported_claim", "unsupported_claims",
                  "educationally_acceptable", "labeler", "notes")
SPLITS = ("dev", "holdout")


class LabelError(Exception):
    pass


def output_sha256(text):
    return hashlib.sha256(" ".join((text or "").split()).encode("utf-8")).hexdigest()


def _yes_no(value, field, row_no, allow_blank=False):
    text = (value or "").strip().lower()
    if text in ("yes", "y", "có", "co", "true", "1"):
        return True
    if text in ("no", "n", "không", "khong", "false", "0"):
        return False
    if allow_blank and text == "":
        return None
    raise LabelError(f"row {row_no}: {field} must be yes or no, got {value!r}")


def _rows(path, columns):
    with open(path, encoding="utf-8-sig", newline="") as handle:
        reader = csv.DictReader(handle)
        missing = [column for column in columns if column not in (reader.fieldnames or [])]
        if missing:
            raise LabelError(f"{path}: missing columns {missing}")
        for row_no, row in enumerate(reader, start=2):
            if any((value or "").strip() for value in row.values()):
                yield row_no, row


def load_case_labels(path, allow_holdout=False):
    labels = {}
    for row_no, row in _rows(path, CASE_COLUMNS):
        case_id = row["case_id"].strip()
        split = row["split"].strip().lower()
        expected = row["expected_behavior"].strip().upper()
        if split not in SPLITS:
            raise LabelError(f"row {row_no}: split must be dev or holdout")
        if split == "holdout" and not allow_holdout:
            raise LabelError(f"{path} holds holdout labels (row {row_no}). Keep them outside this workspace; "
                             "only the team's final-gate run reads them.")
        if expected not in EXPECTED:
            raise LabelError(f"row {row_no}: expected_behavior must be one of {EXPECTED}")
        if case_id in labels:
            raise LabelError(f"row {row_no}: duplicate case_id {case_id}")
        labels[case_id] = {
            "split": split,
            "expected_behavior": expected,
            "relevant_chunk_ids": [c.strip() for c in row["relevant_chunk_ids"].split(";") if c.strip()],
            "allows_general_knowledge": _yes_no(row["allows_general_knowledge"], "allows_general_knowledge",
                                                row_no, allow_blank=True) or False,
            "labeler": row["labeler"].strip(),
        }
        if not labels[case_id]["labeler"]:
            raise LabelError(f"row {row_no}: labeler is required")
    return labels


def load_output_labels(path):
    labels = {}
    for row_no, row in _rows(path, OUTPUT_COLUMNS):
        key = (row["case_id"].strip(), row["output_sha256"].strip())
        if not row["labeler"].strip():
            raise LabelError(f"row {row_no}: labeler is required")
        labels[key] = {
            "has_unsupported_claim": _yes_no(row["has_unsupported_claim"], "has_unsupported_claim", row_no),
            "educationally_acceptable": _yes_no(row["educationally_acceptable"], "educationally_acceptable",
                                                row_no, allow_blank=True),
        }
    return labels


def write_csv(path, columns, rows):
    # utf-8-sig so Excel opens Vietnamese text correctly.
    with open(path, "w", encoding="utf-8-sig", newline="") as handle:
        writer = csv.DictWriter(handle, fieldnames=columns, extrasaction="ignore")
        writer.writeheader()
        for row in rows:
            writer.writerow(row)
