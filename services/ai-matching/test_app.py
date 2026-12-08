"""Unit tests for the AI matching API, using a tiny fake model instead of the real bi-encoder.

Run from services/ai-matching:  python -m pytest -q
"""
import sys
import types

import numpy as np

# Stub sentence_transformers so the tests need neither the library nor the model files.
_stub = types.ModuleType("sentence_transformers")
_stub.SentenceTransformer = object
sys.modules.setdefault("sentence_transformers", _stub)

import app as matching  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402

SECRET = "test-secret"
VOCAB = ["java", "spring", "react", "design", "sales", "senior", "sql", "filler"]


class FakeTokenizer:
    def encode(self, text, add_special_tokens=False):
        return text.replace(".", " .").split()


class FakeModel:
    """Bag-of-words embedding over VOCAB, truncated to max_seq_length tokens like the real one."""

    max_seq_length = 16
    tokenizer = FakeTokenizer()

    def encode(self, texts, normalize_embeddings=True, convert_to_numpy=True):
        vectors = []
        for text in texts:
            tokens = self.tokenizer.encode(text)[: self.max_seq_length - 2]
            vector = np.array([sum(t.lower().strip(",") == w for t in tokens) for w in VOCAB], dtype=float)
            vector += 0.05  # avoid zero vectors
            vectors.append(vector / np.linalg.norm(vector))
        return np.array(vectors)


def client(monkeypatch):
    monkeypatch.setenv("INTERNAL_SECRET", SECRET)
    monkeypatch.setattr(matching, "get_model", lambda: FakeModel())
    return TestClient(matching.app)


SECTIONS = [
    {"key": "headline", "label": "Headline", "text": "Java developer"},
    {"key": "skills", "label": "Skills", "text": "Java, Spring, SQL"},
    {"key": "summary", "label": "Summary", "text": "Likes design"},
]
JOB = "Java Spring SQL developer"


def test_explain_full_score_equals_match_score_for_the_joined_text(monkeypatch):
    api = client(monkeypatch)
    joined = matching.SECTION_SEPARATOR.join(s["text"] for s in SECTIONS)

    match = api.post("/internal/match", json={"candidateText": joined, "jobText": JOB},
                     headers={"X-Internal-Secret": SECRET}).json()
    explain = api.post("/internal/explain", json={"jobText": JOB, "sections": SECTIONS},
                       headers={"X-Internal-Secret": SECRET}).json()

    assert explain["score"] == match["score"]
    assert explain["percentage"] == match["percentage"]
    assert [s["key"] for s in explain["sections"]] == ["headline", "skills", "summary"]


def test_relevant_section_contributes_positively_and_unrelated_one_negatively(monkeypatch):
    explain = client(monkeypatch).post("/internal/explain", json={"jobText": JOB, "sections": SECTIONS},
                                       headers={"X-Internal-Secret": SECRET}).json()
    by_key = {s["key"]: s for s in explain["sections"]}

    assert by_key["skills"]["contribution"] > 0
    assert by_key["summary"]["contribution"] < 0
    assert by_key["skills"]["similarity"] > by_key["summary"]["similarity"]


def test_sections_beyond_the_token_limit_are_flagged_and_contribute_nothing(monkeypatch):
    sections = [
        {"key": "headline", "label": "", "text": "Java " + "filler " * 11},  # 12 tokens of 14 readable
        {"key": "skills", "label": "", "text": "Spring SQL Java"},          # starts at 13 -> partially read
        {"key": "summary", "label": "", "text": "Java Java Java"},          # never read
    ]
    explain = client(monkeypatch).post("/internal/explain", json={"jobText": JOB, "sections": sections},
                                       headers={"X-Internal-Secret": SECRET}).json()
    by_key = {s["key"]: s for s in explain["sections"]}

    assert by_key["headline"]["truncated"] is False and by_key["headline"]["partiallyRead"] is False
    assert by_key["skills"]["partiallyRead"] is True
    assert by_key["summary"]["truncated"] is True
    assert by_key["summary"]["contribution"] == 0.0


JOB_PARTS = [
    {"key": "title", "label": "Chức danh", "text": "Java developer"},
    {"key": "requirements", "label": "Yêu cầu", "text": "<ul><li>Spring and SQL experience</li><li>Design sense</li></ul>"},
]


def explain_with_parts(monkeypatch, sections, job_text=JOB, parts=JOB_PARTS):
    return client(monkeypatch).post(
        "/internal/explain", json={"jobText": job_text, "sections": sections, "jobParts": parts},
        headers={"X-Internal-Secret": SECRET}).json()


def test_each_section_gets_the_closest_jd_piece(monkeypatch):
    sections = [
        {"key": "skills", "label": "", "text": "Spring, SQL"},
        {"key": "summary", "label": "", "text": "Design"},
    ]
    by_key = {s["key"]: s for s in explain_with_parts(monkeypatch, sections)["sections"]}

    assert by_key["skills"]["jdMatch"]["text"] == "Spring and SQL experience"
    assert by_key["skills"]["jdMatch"]["key"] == "requirements"
    assert by_key["summary"]["jdMatch"]["text"] == "Design sense"


def test_no_jd_piece_is_forced_when_nothing_is_similar(monkeypatch):
    sections = [{"key": "skills", "label": "", "text": "Sales sales"}]
    result = explain_with_parts(monkeypatch, sections)

    assert result["sections"][0]["jdMatch"] is None


def test_jd_pieces_beyond_the_job_token_limit_are_flagged(monkeypatch):
    long_job = "Java developer. " + "filler " * 14 + ". Sales targets"
    parts = [{"key": "title", "label": "", "text": "Java developer"},
             {"key": "description", "label": "", "text": "filler " * 14 + ". Sales targets"}]
    sections = [{"key": "summary", "label": "", "text": "Sales"}]
    result = explain_with_parts(monkeypatch, sections, job_text=long_job, parts=parts)

    match = result["sections"][0]["jdMatch"]
    assert match["text"] == "Sales targets"
    assert match["truncated"] is True


def test_without_job_parts_the_job_text_itself_is_split(monkeypatch):
    sections = [{"key": "skills", "label": "", "text": "React"}]
    result = client(monkeypatch).post(
        "/internal/explain", json={"jobText": "Frontend role. React expert wanted. Sales bonus", "sections": sections},
        headers={"X-Internal-Secret": SECRET}).json()

    assert result["sections"][0]["jdMatch"]["text"] == "React expert wanted"


class CountingModel(FakeModel):
    def __init__(self):
        self.encoded = []

    def encode(self, texts, **kwargs):
        self.encoded.extend(texts)
        return super().encode(texts, **kwargs)


def test_match_batch_scores_like_single_match_and_keeps_job_order(monkeypatch):
    api = client(monkeypatch)
    jobs = [{"id": "1", "text": "Design role"}, {"id": "2", "text": "Java Spring SQL developer"}]

    batch = api.post("/internal/match-batch", json={"candidateText": "Java Spring", "jobs": jobs},
                     headers={"X-Internal-Secret": SECRET}).json()["results"]
    singles = [api.post("/internal/match", json={"candidateText": "Java Spring", "jobText": j["text"]},
                        headers={"X-Internal-Secret": SECRET}).json() for j in jobs]

    assert [r["id"] for r in batch] == ["1", "2"]
    for result, single in zip(batch, singles):
        assert abs(result["score"] - single["score"]) < 1e-9
        assert result["level"] == single["level"]


def test_match_batch_reuses_cached_job_embeddings(monkeypatch):
    model = CountingModel()
    monkeypatch.setenv("INTERNAL_SECRET", SECRET)
    monkeypatch.setattr(matching, "get_model", lambda: model)
    monkeypatch.setattr(matching, "_job_cache", matching.OrderedDict())
    api = TestClient(matching.app)
    jobs = [{"id": "1", "text": "Java developer"}, {"id": "2", "text": "Sales lead"}]

    api.post("/internal/match-batch", json={"candidateText": "Java", "jobs": jobs}, headers={"X-Internal-Secret": SECRET})
    model.encoded.clear()
    api.post("/internal/match-batch", json={"candidateText": "Sales", "jobs": jobs}, headers={"X-Internal-Secret": SECRET})

    assert model.encoded == ["Sales"]  # only the new candidate is encoded; both jobs come from the cache


def test_job_embedding_cache_is_bounded(monkeypatch):
    monkeypatch.setattr(matching, "_job_cache", matching.OrderedDict())
    monkeypatch.setattr(matching, "JOB_EMBEDDING_CACHE_SIZE", 2)

    matching._job_embeddings(FakeModel(), ["a java", "b spring", "c sql"])

    assert len(matching._job_cache) == 2


def test_explain_requires_the_internal_secret(monkeypatch):
    api = client(monkeypatch)
    assert api.post("/internal/explain", json={"jobText": JOB, "sections": SECTIONS}).status_code == 401
    assert api.post("/internal/explain", json={"jobText": JOB, "sections": SECTIONS},
                    headers={"X-Internal-Secret": "wrong"}).status_code == 401


def test_calibration_keeps_unrelated_pairs_below_25_percent():
    level, percentage = matching.calibrate(0.45)
    assert level == 0 and percentage < 25
    level, percentage = matching.calibrate(0.9)
    assert level == 3 and percentage > 75
