"""Deterministic reading of a tutor reply: answered, refused, busy or failed.

The phrases mirror StudentFacingMessages, CourseAnswerResultService.validateGrounding and
CourseAnswerGenerationStageService.insufficientMaterial
on main ef12181a. When those texts change, update REFUSAL_PHRASES / BUSY_PHRASES and the tests.
"""
import unicodedata

ANSWERED = "ANSWERED"
REFUSED = "REFUSED"
BUSY = "BUSY"
ERROR = "ERROR"
OUTCOMES = (ANSWERED, REFUSED, BUSY, ERROR)

NOT_IN_MATERIAL_MARKER = "[[NOT_IN_MATERIAL]]"

# Accent-folded, lower-case fragments.
REFUSAL_PHRASES = (
    "chua du noi dung de tra loi chac chan",          # insufficientMaterial(): escalation to the teacher
    "chua tong hop duoc cau tra loi tu tai lieu",     # RAG_EMPTY
    "tai lieu mon chua co chuong khop",                # no matching chapter
    "chua co tai lieu cua mon",                        # validateGrounding(): no chunks retrieved
    "se duoc chuyen cho giao vien",                    # any reply that hands the question to the teacher
)
BUSY_PHRASES = (
    "chua soan xong",
    "xu ly hoi cham",
    "chua tao duoc cau tra loi",
    "chua giang duoc phan nay",
    "chua phan tich xong",
)


def fold(text):
    """Lower-case, strip Vietnamese diacritics (đ -> d) and collapse whitespace."""
    if not text:
        return ""
    decomposed = unicodedata.normalize("NFD", text.replace("đ", "d").replace("Đ", "D"))
    stripped = "".join(ch for ch in decomposed if unicodedata.category(ch) != "Mn")
    return " ".join(stripped.lower().split())


def classify(answer, escalated=False, outcome_field=None, transport_error=False):
    """Return one of OUTCOMES for a reply. A transport or HTTP failure is ERROR, never a refusal."""
    if transport_error:
        return ERROR
    text = answer or ""
    if escalated or (outcome_field or "").upper() == "NEEDS_MENTOR" or NOT_IN_MATERIAL_MARKER in text:
        return REFUSED
    folded = fold(text)
    if not folded:
        return BUSY
    # The platform's refusal and busy notices replace the whole reply; a long lesson that happens to
    # quote one of these phrases is still an answer.
    if len(folded) < 600 and any(phrase in folded for phrase in REFUSAL_PHRASES):
        return REFUSED
    if len(folded) < 400 and any(phrase in folded for phrase in BUSY_PHRASES):
        return BUSY
    return ANSWERED


def has_vietnamese_diacritics(text):
    return bool(text) and fold(text) != " ".join((text or "").lower().split())
