import glob
import hashlib
import json
import logging
import os
import re
import threading
from collections import OrderedDict
from functools import lru_cache

from urllib.parse import unquote

from fastapi import FastAPI, Header, HTTPException, Request
from fastapi.concurrency import run_in_threadpool
from pydantic import BaseModel, ConfigDict, Field
from sentence_transformers import SentenceTransformer

import cv_parser

log = logging.getLogger("rms.ai-matching")

app = FastAPI(title="RMS AI Matching", docs_url=None, redoc_url=None)
_model_lock = threading.Lock()

MODEL_PATH = os.environ.get("MODEL_PATH", "/models/E9_biencoder_combined")

# Relevance classes the bi-encoder was fine-tuned on (max_label = 3).
RELEVANCE_LABELS = ("Not Relevant", "Low Relevance", "Relevant", "Highly Relevant")
# Cosine thresholds separating the four classes, calibrated on the dev set during training.
# Used only if the model directory does not ship its eval_*.json.
DEFAULT_THRESHOLDS = (0.6327, 0.7639, 0.8506)


def _load_thresholds(model_path: str) -> tuple[float, float, float]:
    for path in sorted(glob.glob(os.path.join(model_path, "eval_*.json"))):
        try:
            with open(path, encoding="utf-8") as handle:
                values = json.load(handle).get("calibrated_thresholds")
            if (isinstance(values, list) and len(values) == len(RELEVANCE_LABELS) - 1
                    and all(isinstance(v, (int, float)) for v in values)
                    and 0.0 < values[0] < values[1] < values[2] < 1.0):
                return tuple(float(v) for v in values)
            log.warning("Ignoring invalid calibrated_thresholds in %s", path)
        except (OSError, ValueError) as error:
            log.warning("Could not read thresholds from %s: %s", path, error)
    return DEFAULT_THRESHOLDS


THRESHOLDS = _load_thresholds(MODEL_PATH)


@lru_cache(maxsize=1)
def get_model():
    return SentenceTransformer(MODEL_PATH)


def calibrate(score: float) -> tuple[int, float]:
    """Map a raw cosine similarity onto the model's relevance classes.

    Each class occupies an equal 25-point band of the percentage scale, interpolated
    linearly between its calibrated thresholds. A pair the model considers
    "Not Relevant" therefore always lands below 25%, instead of showing the raw
    cosine (typically 0.4-0.5 for unrelated texts) as a misleading 40-50%.
    """
    bounds = (0.0, *THRESHOLDS, 1.0)
    clipped = max(0.0, min(1.0, score))
    level = sum(1 for threshold in THRESHOLDS if clipped >= threshold)
    low, high = bounds[level], bounds[level + 1]
    fraction = (clipped - low) / (high - low) if high > low else 0.0
    band = 100.0 / len(RELEVANCE_LABELS)
    return level, round(min(100.0, (level + fraction) * band), 2)


class MatchRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True, extra="forbid")
    candidate_text: str = Field(min_length=1, max_length=20000, alias="candidateText")
    job_text: str = Field(min_length=1, max_length=20000, alias="jobText")


class MatchResponse(BaseModel):
    score: float = Field(description="Raw cosine similarity between the two embeddings")
    percentage: float = Field(description="Calibrated match percentage, 0-100")
    level: int = Field(description="Relevance class index, 0 (Not Relevant) to 3 (Highly Relevant)")
    label: str = Field(description="Relevance class name")


class ExplainSection(BaseModel):
    model_config = ConfigDict(extra="forbid")
    key: str = Field(min_length=1, max_length=64)
    label: str = Field(default="", max_length=200)
    text: str = Field(min_length=1, max_length=20000)


class ExplainRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True, extra="forbid")
    job_text: str = Field(min_length=1, max_length=20000, alias="jobText")
    sections: list[ExplainSection] = Field(min_length=1, max_length=40)
    # Raw job fields (title, skills, requirements, description), split here into sentence-sized
    # pieces to find the closest JD piece for each CV section. Optional: without them, the job
    # text itself is split.
    job_parts: list[ExplainSection] = Field(default_factory=list, max_length=20, alias="jobParts")


class JdMatch(BaseModel):
    key: str = Field(description="Job field the piece comes from: title, skills, requirements, description")
    label: str
    text: str
    similarity: float = Field(description="Raw cosine similarity between the CV section and this JD piece")
    truncated: bool = Field(description="True when the piece lies beyond the job text the model reads")


class SectionExplanation(BaseModel):
    key: str
    label: str
    text: str
    contribution: float = Field(description="Calibrated percentage points lost when this section is removed")
    similarity: float = Field(description="Raw cosine similarity of this section alone with the job")
    truncated: bool = Field(description="True when the model never reads this section (beyond max_seq_length)")
    partiallyRead: bool = Field(description="True when only the start of the section is read")
    jdMatch: JdMatch | None = Field(default=None, description=(
        "Most similar JD piece, or null when none reaches JD_MATCH_MIN_SIMILARITY. This is the "
        "closest part of the job, not the cause of the score: the model compares whole texts."))


class ExplainResponse(MatchResponse):
    sections: list[SectionExplanation]


# Separator used by the profile/job text builders; must stay identical to candidate-service.
SECTION_SEPARATOR = ". "
# Below this cosine a CV section has no meaningful counterpart in the JD, so none is shown
# rather than forcing a misleading "related requirement".
JD_MATCH_MIN_SIMILARITY = float(os.environ.get("JD_MATCH_MIN_SIMILARITY", "0.5"))
MAX_JD_PIECES = 40

_BLOCK_TAG = re.compile(r"</?(li|p|div|br|ul|ol|h[1-6])\b[^>]*>", re.IGNORECASE)
_ANY_TAG = re.compile(r"<[^>]+>")
_SENTENCE_END = re.compile(r"(?<=[.!?;])\s+")


def _jd_pieces(parts: list[tuple[str, str, str]]) -> list[tuple[str, str, str]]:
    """Split job fields into short pieces (one sentence or list item each) a recruiter can read."""
    pieces = []
    for key, label, raw in parts:
        text = _ANY_TAG.sub(" ", _BLOCK_TAG.sub(". ", raw))
        text = _normalize(text)
        candidates = [text] if key in ("title", "skills") else _SENTENCE_END.split(text)
        for candidate in candidates:
            candidate = re.sub(r"^[\s.;,:\-–•]+|[\s.;,:]+$", "", candidate)
            if len(candidate) >= 3:
                pieces.append((key, label, candidate))
    return pieces[:MAX_JD_PIECES]


def _beyond_window(model, job_text: str, piece: str) -> bool:
    """True when the piece starts after the part of the job text the model reads."""
    tokenizer = getattr(model, "tokenizer", None)
    if tokenizer is None:
        return False
    position = job_text.find(piece[:30])
    if position < 0:
        return False  # not locatable (e.g. formatting differs): do not claim it was ignored
    limit = int(getattr(model, "max_seq_length", 128) or 128) - 2
    return len(tokenizer.encode(job_text[:position], add_special_tokens=False)) >= limit


def _require_secret(x_internal_secret: str | None) -> None:
    expected = os.environ.get("INTERNAL_SECRET", "uuid-internal-secret-12345")
    if x_internal_secret is None or x_internal_secret != expected:
        raise HTTPException(status_code=401, detail="Invalid or missing internal secret")


def _normalize(text: str) -> str:
    return " ".join(text.split())


def _encode(model, texts: list[str]):
    with _model_lock:
        return model.encode(texts, normalize_embeddings=True, convert_to_numpy=True)


# Job embeddings depend only on the job text, so they are cached across requests: recommending jobs
# to many candidates then only encodes each candidate profile plus jobs that are new or edited.
JOB_EMBEDDING_CACHE_SIZE = int(os.environ.get("JOB_EMBEDDING_CACHE_SIZE", "5000"))
_job_cache: "OrderedDict[str, object]" = OrderedDict()
_job_cache_lock = threading.Lock()


def _cache_key(text: str) -> str:
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def _job_embeddings(model, texts: list[str], extra: list[str] = ()) -> tuple[list, list]:
    """Embeddings for job texts (cached, LRU) plus uncached `extra` texts, encoded in one batch."""
    keys = [_cache_key(text) for text in texts]
    with _job_cache_lock:
        cached = {key: _job_cache[key] for key in keys if key in _job_cache}
        for key in cached:
            _job_cache.move_to_end(key)
    missing = list(dict.fromkeys(text for text, key in zip(texts, keys) if key not in cached))
    vectors = _encode(model, list(extra) + missing) if (extra or missing) else []
    extra_vectors = list(vectors[:len(extra)])
    with _job_cache_lock:
        for text, vector in zip(missing, vectors[len(extra):]):
            key = _cache_key(text)
            cached[key] = vector
            _job_cache[key] = vector
            _job_cache.move_to_end(key)
        while len(_job_cache) > JOB_EMBEDDING_CACHE_SIZE:
            _job_cache.popitem(last=False)
    return [cached[key] for key in keys], extra_vectors


@app.get("/actuator/health")
def health():
    return {"status": "UP"}


@app.post("/internal/match", response_model=MatchResponse)
def match(request: MatchRequest, x_internal_secret: str | None = Header(default=None)):
    _require_secret(x_internal_secret)

    candidate = _normalize(request.candidate_text)
    job = _normalize(request.job_text)
    if not candidate or not job:
        raise HTTPException(status_code=422, detail="Both texts must contain non-whitespace characters")

    vectors = _encode(get_model(), [candidate, job])
    score = float(vectors[0] @ vectors[1])
    level, percentage = calibrate(score)
    return MatchResponse(score=score, percentage=percentage, level=level, label=RELEVANCE_LABELS[level])


class BatchJob(BaseModel):
    model_config = ConfigDict(extra="forbid")
    id: str = Field(min_length=1, max_length=64)
    text: str = Field(min_length=1, max_length=20000)


class MatchBatchRequest(BaseModel):
    model_config = ConfigDict(populate_by_name=True, extra="forbid")
    candidate_text: str = Field(min_length=1, max_length=20000, alias="candidateText")
    jobs: list[BatchJob] = Field(min_length=1, max_length=1000)


class BatchResult(MatchResponse):
    id: str


class MatchBatchResponse(BaseModel):
    results: list[BatchResult]


@app.post("/internal/match-batch", response_model=MatchBatchResponse)
def match_batch(request: MatchBatchRequest, x_internal_secret: str | None = Header(default=None)):
    """Score one candidate against many jobs. The candidate is encoded once and job embeddings come
    from the cache when possible; each score equals what /internal/match returns for the same pair
    (up to floating-point rounding from batching)."""
    _require_secret(x_internal_secret)

    candidate = _normalize(request.candidate_text)
    jobs = [(job.id, _normalize(job.text)) for job in request.jobs]
    if not candidate or any(not text for _, text in jobs):
        raise HTTPException(status_code=422, detail="Candidate and job texts must contain non-whitespace characters")

    job_vectors, (candidate_vector,) = _job_embeddings(get_model(), [text for _, text in jobs], [candidate])
    results = []
    for (job_id, _), job_vector in zip(jobs, job_vectors):
        score = float(candidate_vector @ job_vector)
        level, percentage = calibrate(score)
        results.append(BatchResult(id=job_id, score=score, percentage=percentage, level=level,
                                   label=RELEVANCE_LABELS[level]))
    return MatchBatchResponse(results=results)


# Candidate-service caps uploads at 5 MB; a little headroom for anything it forwards.
MAX_CV_BYTES = 6 * 1024 * 1024


class CvSection(BaseModel):
    key: str
    label: str
    text: str
    scored: bool = Field(description="True when the section is part of the text the model scores")


class CvPeriod(BaseModel):
    start: str = Field(description="YYYY-MM")
    end: str | None = Field(default=None, description="YYYY-MM, or null while the job is ongoing")


class CvParseResponse(BaseModel):
    parserVersion: int
    status: str = Field(description="OK, or UNREADABLE when no usable text could be extracted")
    reason: str | None = Field(default=None, description="Why the CV is unreadable (e.g. too_little_text)")
    sections: list[CvSection] = Field(description="Matching text sections, in the order the model reads them")
    skills: list[str] = Field(description="Items of the CV's skills section")
    periods: list[CvPeriod] = Field(description="Date ranges of the experience section")


class ParserInfo(BaseModel):
    parserVersion: int


@app.get("/internal/cv/parser-info", response_model=ParserInfo)
def parser_info(x_internal_secret: str | None = Header(default=None)):
    _require_secret(x_internal_secret)
    return ParserInfo(parserVersion=cv_parser.PARSER_VERSION)


@app.post("/internal/cv/parse", response_model=CvParseResponse)
async def parse_cv(request: Request, x_internal_secret: str | None = Header(default=None),
                   x_candidate_name: str | None = Header(default=None)):
    """Parse a CV PDF (raw request body) into the sectioned text the model reads.

    X-Candidate-Name (URL-encoded) lets the parser drop the name line reliably.
    """
    _require_secret(x_internal_secret)
    body = await request.body()
    if not body:
        raise HTTPException(status_code=422, detail="The request body must be the CV PDF")
    if len(body) > MAX_CV_BYTES:
        raise HTTPException(status_code=413, detail="CV file is too large")
    name = unquote(x_candidate_name) if x_candidate_name else None
    return await run_in_threadpool(cv_parser.parse_cv, body, name)


def _read_window(model, texts: list[str]) -> list[tuple[bool, bool]]:
    """For each section, whether the model reads none of it / only part of it.

    The bi-encoder silently truncates its input to max_seq_length tokens (incl. [CLS]/[SEP]),
    so sections that start after that point have no influence on the score at all.
    """
    limit = int(getattr(model, "max_seq_length", 128) or 128) - 2  # room for [CLS] and [SEP]
    tokenizer = getattr(model, "tokenizer", None)
    if tokenizer is None:
        return [(False, False)] * len(texts)
    flags, used = [], 0
    for index, text in enumerate(texts):
        piece = (SECTION_SEPARATOR if index else "") + text
        length = len(tokenizer.encode(piece, add_special_tokens=False))
        flags.append((used >= limit, used < limit < used + length))
        used += length
    return flags


@app.post("/internal/explain", response_model=ExplainResponse)
def explain(request: ExplainRequest, x_internal_secret: str | None = Header(default=None)):
    """Leave-one-out explanation of a candidate/job score.

    The full text is the sections joined exactly like the candidate matching text, so the
    returned score equals the score used for ranking. Each section's contribution is the drop
    in calibrated percentage when that section is removed; it can be negative when a section
    pulls the profile away from the job.
    """
    _require_secret(x_internal_secret)

    job = _normalize(request.job_text)
    sections = [(s.key, s.label, _normalize(s.text)) for s in request.sections]
    sections = [s for s in sections if s[2]]
    if not job or not sections:
        raise HTTPException(status_code=422, detail="Job text and at least one section are required")

    texts = [text for _, _, text in sections]
    full = SECTION_SEPARATOR.join(texts)
    without = [SECTION_SEPARATOR.join(texts[:i] + texts[i + 1:]) for i in range(len(texts))]

    job_parts = [(p.key, p.label, p.text) for p in request.job_parts] or [("job", "", job)]
    pieces = _jd_pieces(job_parts)

    model = get_model()
    # Leaving out the only section leaves nothing to score; treat that as similarity 0.
    present = [w for w in without if w]
    batch = [full, job] + present + texts + [text for _, _, text in pieces]
    vectors = _encode(model, batch)
    full_vec, job_vec = vectors[0], vectors[1]
    rest = list(vectors[2:])
    without_vecs = [rest.pop(0) if w else None for w in without]
    section_vecs = rest[:len(texts)]
    piece_vecs = rest[len(texts):]

    score = float(full_vec @ job_vec)
    level, percentage = calibrate(score)
    windows = _read_window(model, texts)
    piece_unread = [_beyond_window(model, job, text) for _, _, text in pieces]

    explained = []
    for (key, label, text), without_vec, section_vec, (truncated, partial) in zip(
            sections, without_vecs, section_vecs, windows):
        without_score = float(without_vec @ job_vec) if without_vec is not None else 0.0
        contribution = 0.0 if truncated else round(percentage - calibrate(without_score)[1], 2)
        jd_match = None
        if piece_vecs:
            similarities = [float(section_vec @ vec) for vec in piece_vecs]
            best = max(range(len(similarities)), key=similarities.__getitem__)
            if similarities[best] >= JD_MATCH_MIN_SIMILARITY:
                piece_key, piece_label, piece_text = pieces[best]
                jd_match = JdMatch(key=piece_key, label=piece_label, text=piece_text,
                                   similarity=round(similarities[best], 4), truncated=piece_unread[best])
        explained.append(SectionExplanation(
            key=key, label=label, text=text, contribution=contribution,
            similarity=round(float(section_vec @ job_vec), 4),
            truncated=truncated, partiallyRead=partial, jdMatch=jd_match))

    return ExplainResponse(score=score, percentage=percentage, level=level,
                           label=RELEVANCE_LABELS[level], sections=explained)
