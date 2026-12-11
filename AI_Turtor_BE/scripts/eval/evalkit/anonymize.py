"""Redaction of personal data before any case leaves the machine that exported it.

Known people (names, student codes, emails, phones from the export's PII lines) are replaced
first; then generic patterns catch what the dictionary missed. Internal ids become salted,
non-reversible pseudonyms that stay stable across exports made with the same salt.
"""
import hashlib
import re

EMAIL = re.compile(r"[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}")
# Vietnamese mobile/landline numbers: 0xxxxxxxxx(x) or +84xxxxxxxxx, optional separators.
PHONE = re.compile(r"(?<![\d.,])(?:\+84|0)(?:[ -]?\d){8,10}(?![\d.,]*\d)")
# FPT-style student codes: two letters and six digits (SE185018, HE170001...).
STUDENT_CODE = re.compile(r"\b[A-Za-z]{2}\d{6}\b")
JWT = re.compile(r"\beyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\b")
SECRET_KEY = re.compile(r"\b(?:sk|gsk|nvapi|xai|AIza)[-_A-Za-z0-9]{16,}\b")


class Redactor:
    def __init__(self, salt, people=()):
        if not salt or len(salt) < 16:
            raise ValueError("pseudonym salt must hold at least 16 characters")
        self._salt = salt
        self.counts = {"person": 0, "email": 0, "phone": 0, "student_code": 0, "token": 0}
        self._names = []  # (text, ignore_case)
        self._patterns = []
        for person in people:
            self.add_person(person)

    def add_person(self, person):
        """person: dict with any of fullName, studentCode, email, phone, username."""
        for key in ("fullName", "username"):
            name = (person.get(key) or "").strip()
            if len(name) >= 3:
                self._names.append((name, True))
                parts = name.split()
                # "Nguyễn Văn Minh" is also written "Văn Minh" or "Minh" in a chat. Those shorter forms
                # match only as written (capitalised): "chứng minh" must stay a word, not a person.
                if len(parts) >= 3:
                    self._names.append((" ".join(parts[-2:]), False))
                if len(parts) >= 2 and len(parts[-1]) >= 3:
                    self._names.append((parts[-1], False))
        for key in ("studentCode", "email", "phone"):
            value = (person.get(key) or "").strip()
            if value:
                self._names.append((value, True))
        # Longest first, so a full name is replaced before its given name.
        self._names = sorted(set(self._names), key=lambda item: len(item[0]), reverse=True)
        self._patterns = [
            re.compile(r"(?<![\w])" + re.escape(name) + r"(?![\w])", re.IGNORECASE if ignore_case else 0)
            for name, ignore_case in self._names
        ]

    def pseudonym(self, kind, value):
        if value is None or value == "":
            return None
        digest = hashlib.sha256((self._salt + "|" + kind + "|" + str(value)).encode("utf-8")).hexdigest()
        return kind[:1] + "-" + digest[:12]

    def text(self, value):
        if not value:
            return value
        out = value
        for pattern in self._patterns:
            out, n = pattern.subn("[NGƯỜI]", out)
            self.counts["person"] += n
        out, n = EMAIL.subn("[EMAIL]", out)
        self.counts["email"] += n
        out, n = JWT.subn("[TOKEN]", out)
        self.counts["token"] += n
        out, n = SECRET_KEY.subn("[TOKEN]", out)
        self.counts["token"] += n
        out, n = STUDENT_CODE.subn("[MSSV]", out)
        self.counts["student_code"] += n
        out, n = PHONE.subn("[SĐT]", out)
        self.counts["phone"] += n
        return out
