"""Reads the few fields that matter from a document photo and checks them against
what the driver typed. It never trusts the OCR on its own: the question it answers
is "is the typed value visible in the photo?"."""
import os
import re

# each OCR run uses one core; the runs themselves go in parallel
os.environ.setdefault("OMP_THREAD_LIMIT", "1")

from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from dataclasses import dataclass, field

import cv2
import numpy as np
import pytesseract

_cmd = os.environ.get("TESSERACT_CMD")
if not _cmd and os.name == "nt":
    _default = r"C:\Program Files\Tesseract-OCR\tesseract.exe"
    if os.path.exists(_default):
        _cmd = _default
if _cmd:
    pytesseract.pytesseract.tesseract_cmd = _cmd

DATE_RE = re.compile(r"(?<!\d)(\d{2})\s*[/.\-]\s*(\d{2})\s*[/.\-]\s*(\d{4})(?!\d)")
VIN_RE = re.compile(r"[A-HJ-NPR-Z0-9]{17}")
TOKEN_RE = re.compile(r"[A-Za-z0-9]+(?:-[A-Za-z0-9]+)?")
PSMS = (11, 6)
TARGET_SIDE = 2000
MAX_SCALE = 2.5


@dataclass
class Result:
    expiry: str = "NONE"          # EXACT or NONE (a date is never accepted "almost")
    number: str = "NONE"          # EXACT, NEAR (one character off) or NONE
    doc_type_evidence: bool = False
    name_checked: bool = False
    name_matched: int = 0
    name_total: int = 0
    notes: list = field(default_factory=list)


def _variants(img):
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    h, w = gray.shape
    scale = min(MAX_SCALE, max(1.0, TARGET_SIDE / max(h, w)))
    if scale != 1.0:
        gray = cv2.resize(gray, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC)
    clahe = cv2.createCLAHE(clipLimit=2.5, tileGridSize=(8, 8)).apply(gray)
    thresh = cv2.adaptiveThreshold(gray, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C,
                                   cv2.THRESH_BINARY, 41, 15)
    return [gray, clahe, thresh]


def _ocr(job):
    image, psm = job
    return pytesseract.image_to_string(image, lang="eng", config=f"--psm {psm}")


def read_texts(img):
    """All variants x page-segmentation modes in parallel. Each run alone is noisy, so the
    verdicts are decided by what appears across the runs, never by a single read."""
    jobs = [(v, psm) for v in _variants(img) for psm in PSMS]
    with ThreadPoolExecutor(max_workers=min(len(jobs), os.cpu_count() or 2)) as pool:
        return list(pool.map(_ocr, jobs))


def _edit_distance(a, b):
    if abs(len(a) - len(b)) > 1:
        return 2
    prev = list(range(len(b) + 1))
    for i, ca in enumerate(a, 1):
        cur = [i]
        for j, cb in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ca != cb)))
        prev = cur
    return prev[-1]


def _clean(s):
    return re.sub(r"[^A-Z0-9]", "", (s or "").upper())


def _dates(texts):
    found = Counter()
    for t in texts:
        for d, m, y in DATE_RE.findall(t):
            if 1 <= int(d) <= 31 and 1 <= int(m) <= 12 and 1980 <= int(y) <= 2100:
                found[f"{d}/{m}/{y}"] += 1
    return found


def _tokens(texts):
    found = Counter()
    for t in texts:
        for tok in TOKEN_RE.findall(t):
            c = _clean(tok)
            if len(c) >= 3:
                found[c] += 1
    return found


def _name_tokens(full_name):
    out = []
    for part in re.split(r"[\s\-]+", full_name or ""):
        if re.fullmatch(r"[A-Za-z]{2,}", part):
            out.append(part.upper())
    return out


def _name_match(claimed, ocr_tokens):
    letters = [t for t in ocr_tokens if t.isalpha()]
    pool = set(letters)
    for text_a, text_b in zip(letters, letters[1:]):
        pool.add(text_a + text_b)
    matched = 0
    for c in claimed:
        if any(c == p or (len(c) >= 4 and _edit_distance(c, p) <= 1) for p in pool):
            matched += 1
    return matched


def _evaluate(texts, doc_type, expiry_iso, claimed_number, full_name):
    res = Result()

    # expiry date: the typed date must be visible, exactly
    try:
        y, m, d = expiry_iso.split("-")
        wanted = f"{d}/{m}/{y}"
    except ValueError:
        wanted = None
        res.notes.append("bad expiry format")
    if wanted and wanted in _dates(texts):
        res.expiry = "EXACT"

    # license number / plate
    claimed = _clean(claimed_number)
    tokens = _tokens(texts)
    if claimed:
        if claimed in tokens:
            res.number = "EXACT"
        elif len(claimed) >= 5 and any(_edit_distance(claimed, t) <= 1 for t in tokens):
            res.number = "NEAR"

    # does the photo look like the right kind of document
    joined = " ".join(texts).upper()
    if doc_type == "DRIVING_LICENSE":
        res.doc_type_evidence = "DRIVING" in joined and "LICENS" in joined
        claimed_names = _name_tokens(full_name)
        if claimed_names:
            res.name_checked = True
            res.name_total = len(claimed_names)
            res.name_matched = _name_match(claimed_names, list(tokens.keys()))
    else:
        vins = [t for t in tokens if len(t) == 17 and VIN_RE.fullmatch(t)
                and sum(c.isdigit() for c in t) >= 4 and sum(c.isalpha() for c in t) >= 4]
        res.doc_type_evidence = bool(vins)
    return res


def analyze(image_bytes, doc_type, expiry_iso, claimed_number, full_name):
    arr = np.frombuffer(image_bytes, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("not an image")
    return _evaluate(read_texts(img), doc_type, expiry_iso, claimed_number, full_name)


def to_text(res):
    return "\n".join([
        f"expiry={res.expiry}",
        f"number={res.number}",
        f"typeEvidence={'true' if res.doc_type_evidence else 'false'}",
        f"nameChecked={'true' if res.name_checked else 'false'}",
        f"nameMatched={res.name_matched}",
        f"nameTotal={res.name_total}",
    ]) + "\n"