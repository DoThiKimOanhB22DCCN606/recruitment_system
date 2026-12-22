"""Turn a CV PDF into the sectioned text the matching model reads.

The bi-encoder reads only the first 128 tokens of its input, and a CV's natural order is the wrong one
for that window: name, e-mail and phone come first, skills often last. So the CV is not fed as extracted.
It is split into sections by its headings, stripped of contact details and dates (they cost tokens and
carry no meaning for the match), and rebuilt in a fixed order: short, high-signal sections first
(headline, skills, job titles, degrees), long free text after. That is the same order the profile-based
matching text used, so the explanation (leave-one-out per section) works unchanged.

Bump PARSER_VERSION on every change to the heuristics: stored parses older than it are redone.
"""
from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass, field
from datetime import date

PARSER_VERSION = 3
MAX_PAGES = 5
MIN_TEXT_CHARS = 300
MIN_LETTER_RATIO = 0.6
MAX_JUNK_RATIO = 0.02
# Skills in the "skills" section the model reads first; the rest move to "skillDetails" (still used by
# the rule-based skill check). Chosen with eval/eval_seed.py: long lists crowd job titles out of the
# 128-token window; 6 and 8 scored the same within noise, 8 drops fewer real skills.
MAX_SKILLS: int | None = 8

STATUS_OK = "OK"
STATUS_UNREADABLE = "UNREADABLE"

# key -> label, in the order the model reads them (high signal first).
SECTION_ORDER = (
    ("headline", "Chức danh trong CV"),
    ("skills", "Kỹ năng"),
    ("experienceTitles", "Vị trí đã làm"),
    ("education", "Học vấn"),
    ("summary", "Mục tiêu / Giới thiệu"),
    ("experienceDetails", "Mô tả kinh nghiệm"),
    ("projects", "Dự án"),
    ("educationDetails", "Mô tả học vấn"),
    ("skillDetails", "Mô tả kỹ năng"),
    ("certifications", "Chứng chỉ / Giải thưởng"),
    ("languages", "Ngoại ngữ"),
    ("other", "Nội dung khác"),
    ("content", "Nội dung CV"),
)
SECTION_LABELS = dict(SECTION_ORDER)
# Sections the model scores ("scored": true). The descriptive rest (experience details, projects, ...)
# stays stored for the rule-based skill check but is not sent to the model: on the seed evaluation it
# raised every score and let unrelated jobs over the level-1 threshold, without improving the ranking
# (eval/eval_seed.py). "content" is the whole CV when no headings were found.
MODEL_SECTIONS = frozenset({"headline", "skills", "experienceTitles", "education", "summary", "content"})


def fold(text: str) -> str:
    """Lowercase, accents removed (đ -> d), non-alphanumerics collapsed to single spaces."""
    text = unicodedata.normalize("NFD", text.lower().replace("đ", "d").replace("Đ", "d"))
    text = "".join(ch for ch in text if unicodedata.category(ch) != "Mn")
    return " ".join(re.sub(r"[^a-z0-9+#]+", " ", text).split())


# Headings, accent-folded. Value: canonical section; None = dropped (no signal for the match).
_HEADINGS = {
    "objective": ["muc tieu nghe nghiep", "muc tieu", "muc tieu cong viec", "career objective", "objective",
                  "objectives", "summary", "professional summary", "career summary", "gioi thieu",
                  "gioi thieu ban than", "about me", "about", "profile", "personal profile", "tom tat",
                  "career goal", "career goals", "dinh huong nghe nghiep"],
    "skills": ["ky nang", "skills", "technical skills", "ky nang chuyen mon", "chuyen mon", "cong nghe",
               "technologies", "tech stack", "core competencies", "competencies", "ky nang mem", "soft skills",
               "programming languages", "tools", "cong cu", "ky nang ky thuat", "hard skills", "expertise"],
    "experience": ["kinh nghiem", "kinh nghiem lam viec", "experience", "work experience",
                   "professional experience", "employment history", "work history", "employment",
                   "qua trinh cong tac", "qua trinh lam viec", "lich su lam viec", "career history"],
    "projects": ["du an", "projects", "personal projects", "du an ca nhan", "du an tieu bieu", "key projects",
                 "du an da tham gia", "project", "selected projects", "academic projects"],
    "education": ["hoc van", "education", "trinh do hoc van", "qua trinh hoc tap", "dao tao",
                  "academic background", "education and training", "trinh do", "bang cap"],
    "certifications": ["chung chi", "certifications", "certificates", "certification", "giai thuong",
                       "awards", "honors", "honors and awards", "achievements", "thanh tich",
                       "chung chi va giai thuong", "awards and certifications"],
    "languages": ["ngoai ngu", "languages", "language", "language skills"],
    None: ["thong tin ca nhan", "personal information", "personal details", "personal info",
           "thong tin lien he", "contact", "contact information", "contacts", "lien he", "nguoi tham chieu",
           "references", "reference", "so thich", "hobbies", "interests", "hoat dong", "activities",
           "extracurricular activities", "hoat dong ngoai khoa", "links", "lien ket", "mang xa hoi",
           "social", "portfolio", "thong tin them", "additional information"],
}
_HEADING_LOOKUP = {phrase: key for key, phrases in _HEADINGS.items() for phrase in phrases}

_BULLET = re.compile(r"^[\s\-–—•●○◦▪▫■□►▶▸▼▽◆◇✓✔*·]+")
_LABEL = re.compile(r"^([^:：]{1,40})[:：]\s*(.*)$")
_EMAIL = re.compile(r"[\w.+-]+@[\w-]+(?:\.[\w-]+)+")
_URL = re.compile(r"(?:https?://|www\.)\S+|\b[\w-]+(?:\.[\w-]+)+/\S*")
_PHONE_CANDIDATE = re.compile(r"\+?[\d(][\d\s.\-()]{7,}\d")
_DMY = re.compile(r"(?<!\d)\d{1,2}[/.]\d{1,2}[/.](?:19|20)\d{2}(?!\d)")
_END_PUNCT = re.compile(r"[.!?;:]$")
_MONTHS = {"jan": 1, "feb": 2, "mar": 3, "apr": 4, "may": 5, "jun": 6, "jul": 7, "aug": 8,
           "sep": 9, "oct": 10, "nov": 11, "dec": 12}
_PRESENT = r"(?:present|now|current|currently|today|nay|hi[eệ]n\s*t[aạ]i|hi[eệ]n\s*nay|[đd][eế]n\s*nay|t[oớ]i\s*nay|to\s*date)"


def _date_pattern(p: str) -> str:
    return (rf"(?:(?:(?:th[aá]ng|thg|t)\s*\.?\s*)?(?P<{p}m>\d{{1,2}})\s*[/.\-]\s*(?P<{p}y>(?:19|20)\d{{2}})"
            rf"|(?P<{p}mn>jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*\.?,?\s+(?P<{p}y2>(?:19|20)\d{{2}})"
            rf"|(?P<{p}y3>(?:19|20)\d{{2}}))")


_RANGE = re.compile(
    rf"(?<![\w/])(?:(?:t[uừ]|from|since)\s+)?{_date_pattern('a')}\s*(?:–|—|-|−|~|to|[đd][eế]n|t[oớ]i|until)\s*"
    rf"(?:{_date_pattern('b')}|(?P<present>{_PRESENT}))(?![\w/])",
    re.IGNORECASE)

_DEGREE = re.compile(r"\b(bachelor|master|ph\.?d|doctor|engineer|associate|diploma|degree|mba|b\.?sc|m\.?sc|"
                     r"b\.?eng|ky su|cu nhan|thac si|tien si|cao dang|trung cap|bang)\b")
_SCHOOL = re.compile(r"\b(university|college|institute|academy|school|dai hoc|hoc vien|truong|cao dang)\b")
_GPA = re.compile(r"^\s*(gpa|cpa|diem trung binh|diem tb|xep loai)\b")
_GAZETTEER = re.compile(r"\b(ho chi minh|hcmc|hcm|tp hcm|sai gon|saigon|ha noi|hanoi|da nang|can tho|hai phong|"
                        r"nha trang|vung tau|binh duong|dong nai|viet nam|vietnam|quan \d+|district|phuong|ward|"
                        r"street|thanh pho|tinh)\b|\bcity$")
_HEADLINE_LABELS = re.compile(r"^(vi tri ung tuyen|vi tri mong muon|vi tri|position|desired position|"
                              r"applying for|chuc danh|title|job title|nganh nghe)$")
_GENDER = {"nam", "nu", "male", "female"}
_COMBINED_ROLE = re.compile(r"\s(?:\||–|—|-|@|at|tại|,)\s", re.IGNORECASE)


_CONNECTOR_END = re.compile(r"(?:[|–—,&/+(-]|\b(?:và|and|of|tại|at|in|with|for|cho|của|với))$", re.IGNORECASE)
_COMPANY = re.compile(r"\b(cong ty|cty|tnhh|jsc|co ltd|ltd|corp|corporation|inc|company|group|tap doan|ngan hang|"
                      r"bank|studio|labs|software|solutions|technologies|technology|agency|startup|sieu thi|"
                      r"vietnam|viet nam)\b")


def _words(text: str) -> int:
    return sum(1 for token in text.split() if re.search(r"\w", token))


@dataclass
class Line:
    text: str
    x0: float
    y0: float
    y1: float
    size: float
    bold: bool
    page: int
    x1: float = 0.0


@dataclass
class Item:
    """One logical line: wrapped physical lines joined back together."""
    text: str
    x0: float
    y1: float
    size: float
    page: int
    last_x1: float = 0.0
    bulleted: bool = False
    last_words: int = 0


@dataclass
class Section:
    key: str | None  # canonical key, None for dropped
    heading: str = ""
    items: list[Item] = field(default_factory=list)


# ---------------------------------------------------------------- extraction

def extract_lines(pdf_bytes: bytes) -> list[Line]:
    import pymupdf  # imported lazily so the matching endpoints do not depend on it

    doc = pymupdf.open(stream=pdf_bytes, filetype="pdf")
    if doc.needs_pass:
        raise ValueError("encrypted")
    lines: list[Line] = []
    for page_no, page in enumerate(doc):
        if page_no >= MAX_PAGES:
            break
        blocks = []
        for block in page.get_text("dict")["blocks"]:
            if block.get("type") != 0:
                continue
            block_lines = []
            for raw in block["lines"]:
                spans = [s for s in raw["spans"] if s["text"].strip()]
                if not spans:
                    continue
                text = "".join(s["text"] for s in raw["spans"]).strip()
                block_lines.append(Line(
                    text=text, x0=raw["bbox"][0], y0=raw["bbox"][1], y1=raw["bbox"][3],
                    size=max(s["size"] for s in spans),
                    bold=any(s["flags"] & 16 or "bold" in s["font"].lower() for s in spans), page=page_no,
                    x1=raw["bbox"][2]))
            if block_lines:
                blocks.append((block["bbox"], block_lines))
        lines.extend(_reading_order(blocks, page.rect.width))
    return lines


def _chars(block) -> int:
    return sum(len(line.text) for line in block[1])


def _column_split(blocks, width: float) -> float | None:
    """x position separating two text columns (sidebar layouts), or None for a single column."""
    total = sum(_chars(b) for b in blocks)
    if total == 0:
        return None
    best, best_score = None, 0
    x = width * 0.2
    while x <= width * 0.8:
        left = sum(_chars(b) for b in blocks if b[0][2] <= x)
        right = sum(_chars(b) for b in blocks if b[0][0] >= x)
        spanning = total - left - right
        if left >= 0.15 * total and right >= 0.15 * total and spanning <= 0.3 * total:
            left_y = [(b[0][1], b[0][3]) for b in blocks if b[0][2] <= x]
            right_y = [(b[0][1], b[0][3]) for b in blocks if b[0][0] >= x]
            # Real columns run side by side: their vertical extents overlap.
            overlap = min(max(y1 for _, y1 in left_y), max(y1 for _, y1 in right_y)) - \
                max(min(y0 for y0, _ in left_y), min(y0 for y0, _ in right_y))
            if overlap > 0 and min(left, right) > best_score:
                best, best_score = x, min(left, right)
        x += 4
    return best


def _merge_rows(lines: list[Line]) -> list[Line]:
    """Sort top to bottom and join pieces on the same row (e.g. a job title and its dates on the right)."""
    rows: list[list[Line]] = []
    for line in sorted(lines, key=lambda l: ((l.y0 + l.y1) / 2, l.x0)):
        center = (line.y0 + line.y1) / 2
        if rows:
            last = rows[-1][0]
            if abs(center - (last.y0 + last.y1) / 2) < 0.5 * max(line.size, last.size):
                rows[-1].append(line)
                continue
        rows.append([line])
    merged = []
    for row in rows:
        row.sort(key=lambda l: l.x0)
        text = row[0].text
        for prev, line in zip(row, row[1:]):
            text += (" | " if line.x0 - prev.x0 > 0 else " ") + line.text
        first = row[0]
        merged.append(Line(text=text, x0=first.x0, y0=min(l.y0 for l in row), y1=max(l.y1 for l in row),
                           size=max(l.size for l in row), bold=any(l.bold for l in row), page=first.page,
                           x1=max(l.x1 for l in row)))
    return merged


def _reading_order(blocks, width: float) -> list[Line]:
    split = _column_split(blocks, width)
    if split is None:
        return _merge_rows([line for _, block_lines in blocks for line in block_lines])
    ordered: list[Line] = []
    region: list = []

    def flush():
        left = [line for bbox, bl in region if bbox[2] <= split for line in bl]
        right = [line for bbox, bl in region if bbox[2] > split for line in bl]
        ordered.extend(_merge_rows(left))
        ordered.extend(_merge_rows(right))
        region.clear()

    for block in sorted(blocks, key=lambda b: b[0][1]):
        bbox = block[0]
        if bbox[0] < split < bbox[2]:  # full-width block (e.g. a header above both columns)
            flush()
            ordered.extend(_merge_rows(block[1]))
        else:
            region.append(block)
    flush()
    return ordered


# ---------------------------------------------------------------- quality gate

def quality_problem(text: str) -> str | None:
    """Why the extracted text is unusable, or None. Scans give no text; broken font encodings give junk."""
    compact = re.sub(r"\s+", "", text)
    if len(compact) < MIN_TEXT_CHARS:
        return "too_little_text"
    letters = sum(ch.isalpha() for ch in compact)
    if letters / len(compact) < MIN_LETTER_RATIO:
        return "too_few_letters"
    junk = sum(1 for ch in compact
               if ch == "�" or 0xE000 <= ord(ch) <= 0xF8FF or unicodedata.category(ch) == "Cc")
    if junk / len(compact) > MAX_JUNK_RATIO:
        return "unmapped_characters"
    # Legacy Vietnamese font encodings (TCVN3, VNI) extract as Latin-1 symbols such as ¸ µ ¶ ¬ ­ ®.
    legacy = sum(1 for ch in compact if 0xA1 <= ord(ch) <= 0xBF and ch not in "°§©®«»·±")
    if legacy / len(compact) > MAX_JUNK_RATIO:
        return "legacy_font_encoding"
    return None


# ---------------------------------------------------------------- dates

def _to_month(match: re.Match, p: str) -> tuple[int, int] | None:
    if match.group(f"{p}y"):
        month, year = int(match.group(f"{p}m")), int(match.group(f"{p}y"))
        return (year, month) if 1 <= month <= 12 else None
    if match.group(f"{p}y2"):
        return int(match.group(f"{p}y2")), _MONTHS[match.group(f"{p}mn").lower()[:3]]
    if match.group(f"{p}y3"):
        return int(match.group(f"{p}y3")), 1
    return None


def date_ranges(text: str) -> list[dict]:
    """Periods written in the text, as {"start": "YYYY-MM", "end": "YYYY-MM" | None (= ongoing)}."""
    periods = []
    for match in _RANGE.finditer(text):
        start = _to_month(match, "a")
        end = None if match.group("present") else _to_month(match, "b")
        if start is None or (end is None and not match.group("present")):
            continue
        if end is not None and end < start:
            continue
        periods.append({"start": f"{start[0]:04d}-{start[1]:02d}",
                        "end": None if end is None else f"{end[0]:04d}-{end[1]:02d}"})
    return periods


def experience_years(periods: list[dict], today: date | None = None) -> float:
    """Total years worked, overlapping periods merged; an ongoing period runs until today.

    Mirrors CandidateServiceImpl.experienceYears in candidate-service (which is what production uses).
    """
    today = today or date.today()
    spans = []
    for period in periods:
        start = date.fromisoformat(period["start"] + "-01")
        end = today if period["end"] is None else min(date.fromisoformat(period["end"] + "-01"), today)
        if start <= today and end >= start:
            spans.append((start, end))
    spans.sort()
    days, current = 0, None
    for start, end in spans:
        if current and start <= current[1]:
            current = (current[0], max(current[1], end))
            continue
        if current:
            days += (current[1] - current[0]).days
        current = (start, end)
    if current:
        days += (current[1] - current[0]).days
    return round(days / 365.25 * 10) / 10


# ---------------------------------------------------------------- cleaning

def _remove_phones(text: str) -> str:
    def replace(match: re.Match) -> str:
        digits = sum(ch.isdigit() for ch in match.group(0))
        return " " if 9 <= digits <= 13 else match.group(0)
    return _PHONE_CANDIDATE.sub(replace, text)


def _tidy(text: str) -> str:
    text = re.sub(r"\(\s*[|,;:–—-]?\s*\)|\[\s*\]", " ", text)
    # Contact labels whose value was removed ("Email: | ...").
    text = re.sub(r"(?:^|(?<=[\s|,;]))(e-?mail|mail|phone|tel|mobile|điện thoại|đt|sđt|website|web|linkedin|"
                  r"github|facebook|zalo|skype|địa chỉ|address|link|links|url|portfolio)\s*:\s*(?=$|[|,;–—])",
                  " ", text, flags=re.IGNORECASE)
    text = re.sub(r"\s*([|–—])\s*(?=[|–—]|$)", " ", text)  # separators left dangling by removals
    text = re.sub(r"([,;:])(?:\s*[,;:])+", r"\1", text)
    text = " ".join(text.split())
    return re.sub(r"^[\s|,;:–—-]+|[\s|,;:–—-]+$", "", text)


def clean(text: str, keep_dates: bool = False) -> str:
    """Contact details and URLs removed; dates removed too unless keep_dates."""
    text = _EMAIL.sub(" ", text)
    text = _URL.sub(" ", text)
    text = _remove_phones(text)
    if not keep_dates:
        text = _RANGE.sub(" ", text)
        text = _DMY.sub(" ", text)
    if re.fullmatch(r"\s*[^:：|–—]{1,30}[:：][\s|,;–—-]*", text):
        return ""  # "Email: <removed>" leaves only its label
    return _tidy(text)


# ---------------------------------------------------------------- structure

def _heading_key(line: Line, seen_heading: bool) -> tuple[bool, str | None]:
    """(is_heading, canonical key). Unknown ALL-CAPS short lines count as 'other' after a first heading."""
    text = _BULLET.sub("", line.text).strip()
    label = _LABEL.match(text)
    if label and label.group(2).strip():
        return False, None  # "Languages: Java, SQL" is content, not a heading
    folded = fold(re.sub(r"\(.*?\)", " ", text))
    if not folded or len(folded.split()) > 6:
        return False, None
    if folded in _HEADING_LOOKUP:
        return True, _HEADING_LOOKUP[folded]
    letters = [ch for ch in text if ch.isalpha()]
    if seen_heading and len(letters) >= 4 and all(ch.isupper() for ch in letters) and len(folded.split()) <= 4:
        return True, "other"
    return False, None


def _items(lines: list[Line]) -> list[Item]:
    """Join wrapped lines back into one item.

    A line continues the previous one only when that one was cut by the layout: it ends with a connector
    ("–", ",", "and") or it runs to the right edge of its column without closing punctuation. Short
    lines (a school name, a skill in a sidebar list) stay separate items.
    """
    right_edge: dict[int, float] = {}
    for line in lines:
        right_edge[line.page] = max(right_edge.get(line.page, 0.0), line.x1)
    items: list[Item] = []
    for line in lines:
        raw = line.text.strip()
        bulleted = bool(_BULLET.match(raw))
        text = _BULLET.sub("", raw).strip()
        if not text:
            continue
        prev = items[-1] if items else None
        if prev is not None and not bulleted and prev.page == line.page and not _LABEL.match(text):
            indent = line.x0 - prev.x0
            aligned = abs(indent) < 3 or (prev.bulleted and 0 < indent < 2.5 * prev.size)
            close = line.y0 - prev.y1 < 0.9 * line.size
            connector = bool(_CONNECTOR_END.search(prev.text))
            # Only running text wraps: a short line (a skill in a sidebar list) is never "cut".
            in_sentence = prev.last_words >= 6 and not _END_PUNCT.search(prev.text)
            full = prev.last_x1 >= right_edge[line.page] - 2.5 * prev.size
            wrapped = in_sentence and full and not _RANGE.search(text) and not _RANGE.search(prev.text)
            lowercase = in_sentence and text[0].islower()
            if aligned and close and (connector or wrapped or lowercase):
                prev.text += " " + text
                prev.y1, prev.last_x1, prev.last_words = line.y1, line.x1, _words(text)
                continue
        items.append(Item(text=text, x0=line.x0, y1=line.y1, size=line.size, page=line.page,
                          last_x1=line.x1, bulleted=bulleted, last_words=_words(text)))
    return items


def _split_sections(lines: list[Line]) -> tuple[list[Line], list[Section]]:
    header: list[Line] = []
    sections: list[Section] = []
    current_lines: list[Line] = []
    current: Section | None = None
    for line in lines:
        is_heading, key = _heading_key(line, current is not None)
        if is_heading:
            if current is not None:
                current.items = _items(current_lines)
                sections.append(current)
            current, current_lines = Section(key=key, heading=_BULLET.sub("", line.text).strip()), []
        elif current is None:
            header.append(line)
        else:
            current_lines.append(line)
    if current is not None:
        current.items = _items(current_lines)
        sections.append(current)
    return header, sections


def _without_name(lines: list[Line], candidate_name: str | None, body_size: float) -> list[Line]:
    """Drop the name line and the initials badge from the top of the CV.

    The candidate's name is known to the caller; without it (or when it is written differently), the
    largest short line without digits among the first lines is taken as the name, as CVs print it biggest.
    """
    kept = [l for l in lines if not (len(l.text.strip()) <= 3 and l.text.strip().isupper())]
    name = fold(candidate_name or "")
    if name:
        named = [l for l in kept if fold(l.text) == name]
        if named:
            return [l for l in kept if all(l is not n for n in named)]
    top = kept[:6]
    if top:
        biggest = max(top, key=lambda l: l.size)
        if biggest.size > body_size * 1.15 and _words(biggest.text) <= 5 and not re.search(r"\d", biggest.text):
            return [l for l in kept if l is not biggest]
    return kept


def _headline(header: list[Line], candidate_name: str | None, body_size: float) -> tuple[str, str]:
    """(headline, leftover long text) from the lines above the first heading."""
    name = fold(candidate_name or "")
    explicit, segments, long_text = None, [], []
    for item in _items(_without_name(header, candidate_name, body_size)):
        label = _LABEL.match(item.text)
        if label:
            if _HEADLINE_LABELS.match(fold(label.group(1))) and label.group(2).strip():
                explicit = explicit or clean(label.group(2))
            continue  # e-mail:, phone:, address:, availability: ...
        text = clean(item.text)
        if name:
            text = re.sub(re.escape(candidate_name or ""), " ", text, flags=re.IGNORECASE)
        for segment in re.split(r"\s*[|–—•·]\s*|\s+-\s+", text):
            segment = _tidy(segment)
            folded = fold(segment)
            if not folded or not re.search(r"[a-z]", folded) or folded in _GENDER or _GAZETTEER.search(folded):
                continue
            if len(segment.split()) > 12:
                long_text.append(segment)
            else:
                segments.append(segment)
    return explicit or (segments[0] if segments else ""), ". ".join(long_text)


def _role_title(text: str) -> str:
    return _tidy(clean(text))


def _short_line(item: Item) -> bool:
    """A line that can be a job title or a company name: short, not a "Label: value", not a sentence."""
    return (_words(item.text) <= 10 and not _LABEL.match(item.text) and not _END_PUNCT.search(item.text)
            and not _RANGE.search(item.text))


def _experience(items: list[Item]) -> tuple[list[str], list[str], list[dict]]:
    """(entry titles "Title - Company", detail texts, periods) of an experience section.

    An entry is anchored on its date range. The text around the dates is the title, the company, or both
    ("Backend Developer | ABC Corp | 2021 - nay"). When only one of them shares the line with the dates,
    the other is the short line just below (a title under "Company   03/2022 - nay") or above (a company
    above "Title (12/2024 – Present)").
    """
    titles, used, periods = [], set(), []
    for index, item in enumerate(items):
        if not _RANGE.search(item.text):
            continue
        periods.extend(date_ranges(item.text))
        used.add(index)
        title = _role_title(item.text)
        following = index + 1 if index + 1 < len(items) and index + 1 not in used \
            and _short_line(items[index + 1]) else None
        if title and not _COMBINED_ROLE.search(f" {title} ") and _words(title) <= 12:
            is_company = bool(_COMPANY.search(fold(title)))
            if following is not None and is_company != bool(_COMPANY.search(fold(items[following].text))):
                other = _tidy(clean(items[following].text))
                used.add(following)
                title = f"{other} - {title}" if is_company else f"{title} - {other}"
            else:
                for back in range(index - 1, -1, -1):
                    if back in used or _RANGE.search(items[back].text):
                        break
                    if not _short_line(items[back]):
                        continue
                    used.add(back)
                    title = f"{title} - {_tidy(clean(items[back].text))}"
                    break
        elif not title:
            # Dates alone on their line: the title is the line(s) just above.
            above = [back for back in range(index - 1, max(index - 3, -1), -1)
                     if back not in used and _short_line(items[back])][:2]
            used.update(above)
            title = " - ".join(_tidy(clean(items[back].text)) for back in reversed(above))
        if title:
            titles.append(re.sub(r"\s*[|–—@]\s*", " - ", title))
    details = [clean(item.text) for index, item in enumerate(items) if index not in used]
    return titles, details, periods


def _education(items: list[Item]) -> tuple[list[str], list[str]]:
    degrees, schools, details = [], [], []
    for item in items:
        folded = fold(item.text)
        text = clean(item.text)
        if _GPA.match(folded) or not text:
            continue
        if _DEGREE.search(folded) and len(text.split()) <= 14:
            degrees.append(text)
        elif _SCHOOL.search(folded) and len(text.split()) <= 12:
            schools.append(text)
        else:
            details.append(text)
    # The school name says little about the role, so only the degree goes into the early "education"
    # section; the school moves to the details (eval/eval_seed.py). Without a degree line, keep the school.
    return (degrees, schools + details) if degrees else (schools, details)


def _skills(items: list[Item]) -> tuple[list[str], list[str]]:
    skills, details, seen = [], [], set()
    for item in items:
        text = clean(item.text)
        label = _LABEL.match(text)
        if label and len(label.group(1).split()) <= 4:
            text = label.group(2)
        parts = [p.strip(" .") for p in re.split(r"[,;|•·]", text)]
        if any(len(p.split()) > 5 for p in parts):
            details.append(text)
            continue
        for part in parts:
            name = re.sub(r"\s*\(.*?\)\s*", " ", part).strip()
            key = fold(name).replace(" ", "")
            if key and key not in seen:
                seen.add(key)
                skills.append(name)
    return skills, details


def _join(parts: list[str]) -> str:
    cleaned = []
    for part in parts:
        part = re.sub(r"[\s.;,:]+$", "", " ".join(part.split()))
        if part:
            cleaned.append(part)
    return ". ".join(cleaned)


def parse_cv(pdf_bytes: bytes, candidate_name: str | None = None) -> dict:
    """Parse a CV PDF. Returns status OK with sections/skills/periods, or UNREADABLE with a reason."""
    try:
        lines = extract_lines(pdf_bytes)
    except Exception as error:  # corrupt, encrypted or not a PDF
        return _unreadable("encrypted" if str(error) == "encrypted" else "invalid_pdf")
    problem = quality_problem(" ".join(line.text for line in lines))
    if problem:
        return _unreadable(problem)

    body_size = sorted(line.size for line in lines)[len(lines) // 2]
    header, sections = _split_sections(lines)
    headline, header_text = _headline(header, candidate_name, body_size)
    texts: dict[str, list[str]] = {key: [] for key, _ in SECTION_ORDER}
    skills: list[str] = []
    periods: list[dict] = []
    if headline:
        texts["headline"].append(headline)

    if not sections:
        # No recognisable headings: keep the CV as one block, minus name, contact details and dates.
        for item in _items(_without_name(lines, candidate_name, body_size)):
            folded = fold(item.text)
            if _LABEL.match(item.text) and not _LABEL.match(item.text).group(2).strip():
                continue
            if not _SCHOOL.search(folded):
                periods.extend(date_ranges(item.text))
            text = clean(item.text)
            if text and text != headline:
                texts["content"].append(text)
    else:
        if header_text:
            texts["summary"].append(header_text)
        for section in sections:
            if section.key is None:
                continue
            if section.key == "experience":
                titles, details, found = _experience(section.items)
                texts["experienceTitles"] += titles
                texts["experienceDetails"] += details
                periods += found
            elif section.key == "education":
                main, details = _education(section.items)
                texts["education"] += main
                texts["educationDetails"] += details
            elif section.key == "skills":
                found, details = _skills(section.items)
                skills += [s for s in found if fold(s).replace(" ", "") not in
                           {fold(k).replace(" ", "") for k in skills}]
                texts["skillDetails"] += details
            elif section.key == "objective":
                texts["summary"] += [clean(item.text) for item in section.items]
            elif section.key in ("projects", "certifications", "languages"):
                texts[section.key] += [clean(item.text) for item in section.items]
            else:
                texts["other"] += [clean(item.text) for item in section.items]
    shown = skills[:MAX_SKILLS] if MAX_SKILLS else skills
    texts["skills"] = [", ".join(shown)] if shown else []
    if len(shown) < len(skills):
        texts["skillDetails"].insert(0, ", ".join(skills[len(shown):]))

    out = []
    for key, label in SECTION_ORDER:
        joined = _join(texts[key])
        if joined:
            out.append({"key": key, "label": label, "text": joined, "scored": key in MODEL_SECTIONS})
    if not out or len(" ".join(s["text"] for s in out)) < MIN_TEXT_CHARS // 2:
        return _unreadable("no_content")
    return {"parserVersion": PARSER_VERSION, "status": STATUS_OK, "reason": None,
            "sections": out, "skills": skills, "periods": periods}


def _unreadable(reason: str) -> dict:
    return {"parserVersion": PARSER_VERSION, "status": STATUS_UNREADABLE, "reason": reason,
            "sections": [], "skills": [], "periods": []}
