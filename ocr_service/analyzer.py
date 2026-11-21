"""Document photo checker for BNS Ride driver verification.

Principle: the OCR is never trusted on its own. Every question is "is the value the driver
typed visibly printed on this document, in the right place, and does the document look like
the real thing?". Anything uncertain is reported as such so the backend can send it to an admin.

What it can and cannot prove (be honest about this in the project report):
  * It proves the typed data is really printed on a document-shaped photo, and that the name on
    the document belongs to the account holder.
  * It cannot prove the card was issued by the Ministry (no public verification API exists).
    The admin review is the final authority; this service only makes that review fast and safe.
"""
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
from pytesseract import Output
from docalign import Template, align

_cmd = os.environ.get("TESSERACT_CMD")
if not _cmd and os.name == "nt":
    _default = r"C:\Program Files\Tesseract-OCR\tesseract.exe"
    if os.path.exists(_default):
        _cmd = _default
if _cmd:
    pytesseract.pytesseract.tesseract_cmd = _cmd

DATE_RE = re.compile(r"(?<!\d)(\d{2})\s*[/.\-]\s*(\d{2})\s*[/.\-]\s*(\d{4})(?!\d)")
ANCHORED_RE = re.compile(r"(?<!\d)(\d{2})\s*[/.\-]\s*(\d{2})\s*[/.\-]\s*(\d{4})\s*[.,:]?\s*4\s*[bBhH8]\b")
VIN_RE = re.compile(r"[A-HJ-NPR-Z0-9]{17}")
SERIAL_RE = re.compile(r"[A-Z]\d{7}[A-Z]{2}")          # e.g. D3412939AA, printed under the photo
TOKEN_RE = re.compile(r"[A-Za-z0-9]+(?:-[A-Za-z0-9]+)?")
PSMS = (6, 11)
ANGLES = (-6, -3, 0, 3, 6)      # photos are rarely perfectly straight; this alone raised
TARGET_SIDE = 2200              # the hit rate of a tilted vehicle license from 1/6 to 13/40
MAX_SCALE = 3.0
MIN_VOTES = 2                   # a value must appear in at least this many runs to count as "printed"
LAYOUT_PASS = 35     # matched points that prove the printed layout of the real card is in the photo
LAYOUT_FAIL = 15     # below this it is clearly not the card
_TEMPLATES = {}
_VARIABLE_AREAS = [(500, 118, 740, 456), (245, 118, 495, 250), (70, 246, 450, 352),
                   (400, 368, 448, 436), (532, 458, 718, 492), (0, 333, 72, 367)]


def _confident(runs):
    """a date seen in fewer than ~20% of the runs is OCR noise (e.g. 2016 misread as 2026)"""
    return max(MIN_VOTES, -(-runs // 5))


@dataclass
class Result:
    expiry: str = "NONE"           # EXACT or NONE (a date is never accepted "almost")
    expiry_note: str = ""          # NOT_FOUND / NOT_LATEST / OK
    expiry_anchored: bool = False  # the typed date was printed right before the ".4b" label
    number: str = "NONE"           # EXACT, NEAR (one character off) or NONE
    doc_type_evidence: bool = False
    structure: str = "SKIP"        # OK / WEAK / FAIL: does it carry the printed structure of the real document
    layout: str = "SKIP"
    layout_points: int = 0
    family: str = "SKIP"           # EXACT / NEAR / NONE / SKIP : typed family name (field 1) is on the card
    given: str = "SKIP"            # same for the given name (field 2)
    order: str = "UNKNOWN"         # OK / BAD / UNKNOWN: family name printed above the given name
    bind: str = "UNKNOWN"          # GOOD / WEAK / NONE / UNKNOWN: card name belongs to the account name
    name_checked: bool = False     # legacy keys, kept so the current backend keeps working
    name_matched: int = 0
    name_total: int = 0
    notes: list = field(default_factory=list)


# ------------------------------------------------------------------ OCR runs

def _prepare(img):
    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    h, w = gray.shape
    return gray, min(MAX_SCALE, max(1.0, TARGET_SIDE / max(h, w)))


def _rotate(gray, angle):
    if angle == 0:
        return gray
    h, w = gray.shape
    m = cv2.getRotationMatrix2D((w / 2, h / 2), angle, 1.0)
    return cv2.warpAffine(gray, m, (w, h), flags=cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE)


def _variants(gray, scale, angle):
    g = _rotate(gray, angle)
    if scale != 1.0:
        g = cv2.resize(g, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC)
    clahe = cv2.createCLAHE(clipLimit=2.5, tileGridSize=(8, 8)).apply(g)
    return [g, clahe]


def _ocr(job):
    image, psm = job
    return pytesseract.image_to_string(image, lang="eng", config=f"--psm {psm}")


def read_texts(img):
    """angles x variants x page-segmentation modes, all in parallel. A single run is noisy, so the
    verdicts are decided by what appears across the runs, never by a single read."""
    gray, scale = _prepare(img)
    jobs = [(v, psm) for a in ANGLES for v in _variants(gray, scale, a) for psm in PSMS]
    with ThreadPoolExecutor(max_workers=min(len(jobs), os.cpu_count() or 2)) as pool:
        return list(pool.map(_ocr, jobs))


# ------------------------------------------------------------------ small helpers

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


def _letters(s):
    return re.sub(r"[^A-Z]", "", (s or "").upper())


def _valid(d, m, y):
    return 1 <= int(d) <= 31 and 1 <= int(m) <= 12 and 1980 <= int(y) <= 2100


def _dates(texts):
    """date -> number of runs it appeared in"""
    found = Counter()
    for t in texts:
        seen = {f"{d}/{m}/{y}" for d, m, y in DATE_RE.findall(t) if _valid(d, m, y)}
        found.update(seen)
    return found


def _anchored_dates(texts):
    found = Counter()
    for t in texts:
        found.update({f"{d}/{m}/{y}" for d, m, y in ANCHORED_RE.findall(t) if _valid(d, m, y)})
    return found


def _sortkey(ddmmyyyy):
    d, m, y = ddmmyyyy.split("/")
    return (int(y), int(m), int(d))


def _tokens(texts):
    found = Counter()
    for t in texts:
        found.update({_clean(tok) for tok in TOKEN_RE.findall(t) if len(_clean(tok)) >= 3})
    return found


# ------------------------------------------------------------------ names

def _ngrams(texts, n_max=3):
    """every run of 1..3 adjacent words, joined, so 'ABD ALRAHMAN' == 'ABDALRAHMAN' == 'ABD AL-RAHMAN'."""
    pool = set()
    for t in texts:
        words = [_letters(w) for w in re.findall(r"[A-Za-z]{2,}", t)]
        for i in range(len(words)):
            joined = ""
            for n in range(n_max):
                if i + n >= len(words):
                    break
                joined += words[i + n]
                pool.add(joined)
    return pool


def _phrase_on_card(typed, pool):
    p = _letters(typed)
    if len(p) < 2:
        return "SKIP"
    if p in pool:
        return "EXACT"
    if len(p) >= 6 and any(abs(len(p) - len(c)) <= 1 and _edit_distance(p, c) <= 1 for c in pool):
        return "NEAR"
    return "NONE"


# Arabic and English spellings of the same name reduce to the same consonant skeleton:
#   Rouzan / Razan / رزان -> RSN      Abd Alrahman / Abdulrahman / Abdelrahman / عبد الرحمن -> BDLRMN
_AR = {
    "ا": "", "أ": "", "إ": "", "آ": "", "ى": "", "ء": "", "ئ": "", "ؤ": "", "ة": "", "ع": "", "و": "", "ي": "",
    "ب": "B", "ت": "T", "ث": "T", "ج": "J", "ح": "", "خ": "K", "د": "D", "ذ": "D", "ر": "R", "ز": "S",
    "س": "S", "ش": "S", "ص": "S", "ض": "D", "ط": "T", "ظ": "D", "غ": "J", "ف": "F", "ق": "K", "ك": "K",
    "ل": "L", "م": "M", "ن": "N", "ه": "",
}


def _skeleton(s):
    s = re.sub(r"[\u064B-\u065F\u0670\u0640]", "", s or "")
    s = "".join(_AR.get(ch, ch) for ch in s.upper())
    s = re.sub(r"[^A-Z]", "", s)
    for a, b in (("PH", "F"), ("KH", "K"), ("GH", "J"), ("SH", "S"), ("TH", "T"), ("DH", "D")):
        s = s.replace(a, b)
    s = s.translate(str.maketrans("QCZGPV", "KKSJBF"))
    s = re.sub(r"[AEIOUYWH]", "", s)
    return re.sub(r"(.)\1+", r"\1", s)


def _bind(parts, account_name):
    """do the names printed on the card belong to the account holder?  GOOD / WEAK / NONE / UNKNOWN"""
    words = [w for w in re.split(r"[\s\-_]+", account_name or "") if w]
    cands = set()
    for i in range(len(words)):
        joined = ""
        for n in range(3):
            if i + n >= len(words):
                break
            joined += words[i + n]
            sk = _skeleton(joined)
            if sk:
                cands.add(sk)
    skels = [_skeleton(p) for p in parts]
    skels = [s for s in skels if s]
    if not cands or not skels:
        return "UNKNOWN"
    ok = sum(1 for s in skels if s in cands or
             (len(s) >= 4 and any(abs(len(s) - len(c)) <= 1 and _edit_distance(s, c) <= 1 for c in cands)))
    return "GOOD" if ok == len(skels) else ("WEAK" if ok else "NONE")


def _name_order(img, family, given):
    """field 1 (family name) is printed above field 2 (given name). UNKNOWN when the boxes can't be located."""
    def longest(phrase):
        ws = [_letters(w) for w in re.findall(r"[A-Za-z]{2,}", phrase)]
        return max(ws, key=len) if ws else ""

    fam, giv = longest(family), longest(given)
    if not fam or not giv or fam == giv:
        return "UNKNOWN"
    gray, scale = _prepare(img)
    big = cv2.resize(gray, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC)
    clahe = cv2.createCLAHE(clipLimit=2.5, tileGridSize=(8, 8)).apply(big)

    def where(boxes, target):
        hits = [top for w, top in boxes if w == target or (len(target) >= 5 and _edit_distance(w, target) <= 1)]
        return min(hits) if hits else None

    for image, psm in ((big, 6), (big, 11), (clahe, 6), (clahe, 11)):
        d = pytesseract.image_to_data(image, lang="eng", config=f"--psm {psm}", output_type=Output.DICT)
        boxes = [(_letters(w), top) for w, top in zip(d["text"], d["top"]) if _letters(w)]
        fy, gy = where(boxes, fam), where(boxes, giv)
        if fy is not None and gy is not None and abs(fy - gy) >= 10:
            return "OK" if fy < gy else "BAD"
    return "UNKNOWN"


# ------------------------------------------------------------------ the checks

def _check_expiry(texts, expiry_iso):
    """The typed date must be printed, AND be the latest date on the document. Everything else printed
    on these cards (birth date, issue date, print date) is in the past, so the real expiry is always the
    last one. This is what stops a driver typing the issue date or the birth date as the expiry."""
    res = Result()
    try:
        y, m, d = expiry_iso.split("-")
        wanted = f"{d}/{m}/{y}"
        int(y), int(m), int(d)
    except ValueError:
        res.notes.append("bad expiry format")
        return res.expiry, "NOT_FOUND", False
    dates = _dates(texts)
    if dates.get(wanted, 0) < MIN_VOTES:
        return "NONE", "NOT_FOUND", False
    need = _confident(len(texts))
    later = [x for x, c in dates.items() if c >= need and _sortkey(x) > _sortkey(wanted)]
    if later:
        return "NONE", "NOT_LATEST", False
    return "EXACT", "OK", wanted in _anchored_dates(texts)


def _check_number(claimed, tokens):
    """EXACT only if the typed value was read in several runs and no one-character-different reading
    won more votes (a single noisy read must never turn a wrong number into a match)."""
    if len(claimed) < 4:
        return "NONE"
    votes = tokens.get(claimed, 0)
    neighbours = [(t, c) for t, c in tokens.items() if t != claimed and len(claimed) >= 5
                  and abs(len(t) - len(claimed)) <= 1 and _edit_distance(claimed, t) <= 1]
    if votes >= MIN_VOTES and not any(c > votes for _, c in neighbours):
        return "EXACT"
    if votes >= 1 or any(c >= MIN_VOTES for _, c in neighbours):
        return "NEAR"
    return "NONE"


def _template():
    if "dl" not in _TEMPLATES:
        path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "templates", "driving_license.jpeg")
        _TEMPLATES["dl"] = Template(path, _VARIABLE_AREAS) if os.path.exists(path) else None
    return _TEMPLATES["dl"]


def _layout(img, doc_type):
    """OK / WEAK / FAIL / SKIP: does the photo carry the PRINTED layout of the real card (emblem, headings,
    guilloche pattern, field labels)? Text typed on plain paper has none of it."""
    tpl = _template() if doc_type == "DRIVING_LICENSE" else None
    if tpl is None:
        return "SKIP", 0
    inliers, _ = align(img, tpl)
    return ("OK" if inliers >= LAYOUT_PASS else "FAIL" if inliers < LAYOUT_FAIL else "WEAK"), inliers


def _structure(texts, tokens, doc_type):
    """returns (OK/WEAK, hits): hits = how many PRINTED proofs of the real document were found"""
    joined = " ".join(texts).upper()
    confident = [d for d, c in _dates(texts).items() if c >= _confident(len(texts))]
    if doc_type == "DRIVING_LICENSE":
        checks = [
            "PALESTINIAN" in joined and "AUTHORITY" in joined,
            any(SERIAL_RE.fullmatch(t) for t in tokens),
            any(len(t) == 9 and t.isdigit() for t in tokens),
            len(confident) >= 3,
        ]
        hits = sum(checks)
        return ("OK" if hits >= 3 else "WEAK"), hits
    vin = any(len(t) == 17 and VIN_RE.fullmatch(t) and sum(c.isdigit() for c in t) >= 4
              and sum(c.isalpha() for c in t) >= 4 for t in tokens)
    return ("OK" if vin and len(confident) >= 2 else "WEAK"), int(vin)


def _evaluate(texts, img, doc_type, expiry_iso, claimed_number, full_name, family_name="", given_name=""):
    res = Result()
    res.expiry, res.expiry_note, res.expiry_anchored = _check_expiry(texts, expiry_iso)

    claimed = _clean(claimed_number)
    tokens = _tokens(texts)
    if claimed:
        res.number = _check_number(claimed, tokens)

    res.structure, hits = _structure(texts, tokens, doc_type)
    layout, inliers = _layout(img, doc_type)
    res.layout, res.layout_points = layout, inliers
    if layout == "FAIL" or (doc_type == "DRIVING_LICENSE" and layout == "WEAK" and hits == 0):
        # not the card, or a card-shaped photo with NOTHING printed on it (notebook, blank paper)
        res.structure = "FAIL"
    elif layout == "WEAK" and res.structure == "OK":
        res.structure = "WEAK"
    joined = " ".join(texts).upper()
    if doc_type == "DRIVING_LICENSE":
        res.doc_type_evidence = "DRIVING" in joined and "LICENS" in joined
        if family_name.strip() and given_name.strip():
            pool = _ngrams(texts)
            res.family = _phrase_on_card(family_name, pool)
            res.given = _phrase_on_card(given_name, pool)
            res.order = _name_order(img, family_name, given_name) if "NONE" not in (res.family, res.given) else "UNKNOWN"
            res.bind = _bind([family_name, given_name], full_name)
            res.name_checked = True
            res.name_total = 2
            res.name_matched = sum(1 for x in (res.family, res.given) if x in ("EXACT", "NEAR"))
        else:
            # old backend (only the account name is sent): same behaviour as before, so nothing is lost
            # until the app and backend send the two name fields
            pool = _ngrams(texts)
            parts = [w for w in re.findall(r"[A-Za-z]{2,}", full_name or "")]
            if parts:
                states = [_phrase_on_card(w, pool) for w in parts]
                res.name_checked = True
                res.name_total = len(parts)
                res.name_matched = sum(1 for x in states if x in ("EXACT", "NEAR"))
    else:
        res.doc_type_evidence = res.structure == "OK"
    return res


def analyze(image_bytes, doc_type, expiry_iso, claimed_number, full_name, family_name="", given_name=""):
    arr = np.frombuffer(image_bytes, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("not an image")
    res = _evaluate(read_texts(img), img, doc_type, expiry_iso, claimed_number, full_name, family_name, given_name)
    print(f"Document analysis: type={doc_type} layout={res.layout} points={res.layout_points} "
          f"structure={res.structure} typeEvidence={res.doc_type_evidence} "
          f"expiry={res.expiry}/{res.expiry_note} number={res.number} bind={res.bind}", flush=True)
    return res


def _b(v):
    return "true" if v else "false"


def to_text(res):
    return "\n".join([
        f"expiry={res.expiry}",
        f"expiryNote={res.expiry_note}",
        f"expiryAnchored={_b(res.expiry_anchored)}",
        f"number={res.number}",
        f"typeEvidence={_b(res.doc_type_evidence)}",
        f"structure={res.structure}",
        f"layout={res.layout}",
        f"layoutPoints={res.layout_points}",
        f"family={res.family}",
        f"given={res.given}",
        f"order={res.order}",
        f"bind={res.bind}",
        f"nameChecked={_b(res.name_checked)}",
        f"nameMatched={res.name_matched}",
        f"nameTotal={res.name_total}",
    ]) + "\n"