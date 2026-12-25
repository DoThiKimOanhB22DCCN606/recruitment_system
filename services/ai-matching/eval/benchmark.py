"""Official comparison of the fine-tuned bi-encoder (FT, E9) with its base model (OG) on public data.

  TalentCLEF 2026, Task A (development set)   10 jobs x 472 resumes in English and the same in Spanish,
                                              relevance annotated by experts. Primary metric: MAP, the
                                              metric of the TalentCLEF leaderboard.
  HZeroxium/cv-job                            1,603 one-sentence Vietnamese CVs, each with two jobs.
                                              Primary metric: how often the matching job scores above
                                              the wrong one. Undocumented labels: supporting evidence only.

Both models read the raw text up to their 128-token limit. TF-IDF, which reads everything, is the
baseline. Every metric uses the raw cosine, so no thresholds are involved. Confidence intervals: paired
bootstrap; the English and Spanish versions of a TalentCLEF job are resampled together, and so are
HZeroxium rows that repeat a CV.

Usage (from services/ai-matching):
  python eval/benchmark.py            downloads, encodes (a few minutes on CPU, then cached), evaluates
  python eval/benchmark_charts.py     charts and the Vietnamese results page from the JSON
"""
from __future__ import annotations

import hashlib
import json
import subprocess
import sys
import urllib.request
import zipfile
from pathlib import Path

import numpy as np

import compare_models as cm
import eval_seed as es

OUT = Path(__file__).resolve().parent / "benchmark"
CACHE = Path.home() / ".cache" / "rms-ai-eval"
FT_PATH = es.REPO / "E9_biencoder_combined"
TALENTCLEF_URL = "https://zenodo.org/api/records/19652670/files/TaskA.zip/content"
TALENTCLEF_MD5 = "431ec3b693ae1ba24fe04793f9c1f750"
HZ_REVISION = "949377ffe412d2008ad939a9469877f2802c0b3d"
SETS = ("talentclef", "hzeroxium")
MODELS = ("OG", "FT")
RESAMPLES = 10000


# ---------------------------------------------------------------- data

def talentclef() -> dict[str, dict]:
    archive = CACHE / "talentclef2026-TaskA.zip"
    if not archive.exists():
        CACHE.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen(TALENTCLEF_URL, timeout=120) as reply:
            data = reply.read()
        if hashlib.md5(data).hexdigest() != TALENTCLEF_MD5:
            raise SystemExit("TaskA.zip is not the version this benchmark was written for")
        archive.write_bytes(data)
    out = {}
    with zipfile.ZipFile(archive) as z:
        for lang in ("en", "es"):
            base, part = f"TaskA/development/{lang}/", {}
            for kind in ("queries", "corpus"):
                names = sorted(n for n in z.namelist() if n.startswith(base + kind + "/") and not n.endswith("/"))
                part[kind] = {Path(n).stem: " ".join(z.read(n).decode("utf-8").split()) for n in names}
            jobs, cvs = ({key: i for i, key in enumerate(part[k])} for k in ("queries", "corpus"))
            relevant = np.zeros((len(jobs), len(cvs)), int)
            for line in z.read(base + "qrels.tsv").decode("utf-8").splitlines():
                job, _, cv, grade = line.split("\t")
                relevant[jobs[job], cvs[cv]] = int(grade)
            out[lang] = {"jobs": list(part["queries"].values()), "cvs": list(part["corpus"].values()), "relevant": relevant}
    return out


def hzeroxium():
    import pandas as pd
    from huggingface_hub import hf_hub_download
    return pd.concat([pd.read_parquet(hf_hub_download("HZeroxium/cv-job", f"data/{s}-00000-of-00001.parquet",
                                                      repo_type="dataset", revision=HZ_REVISION))
                      for s in ("train", "test")], ignore_index=True)


def texts_of(name: str) -> list[str]:
    if name == "talentclef":
        return [t for part in talentclef().values() for key in ("jobs", "cvs") for t in part[key]]
    frame = hzeroxium()
    return [" ".join(t.split()) for column in ("cv", "job1", "job2") for t in frame[column]]


# ---------------------------------------------------------------- embeddings

def cache_file(model: str, name: str) -> Path:
    source = FT_PATH / "model.safetensors"
    version = cm.BASE_REVISION if model == "OG" else f"{source.stat().st_size}-{int(source.stat().st_mtime)}"
    data = HZ_REVISION if name == "hzeroxium" else TALENTCLEF_MD5
    return CACHE / f"{model}-{name}-{hashlib.md5((version + data).encode()).hexdigest()[:10]}.npz"


def encode(model_name: str, name: str) -> None:
    import torch
    from sentence_transformers import SentenceTransformer
    torch.set_num_threads(max(1, torch.get_num_threads() // 2))
    model = SentenceTransformer(cm.BASE_MODEL, revision=cm.BASE_REVISION) if model_name == "OG" else SentenceTransformer(str(FT_PATH))
    unique = list(dict.fromkeys(texts_of(name)))
    vectors = model.encode(unique, normalize_embeddings=True, batch_size=32)
    limit = model.max_seq_length
    read = [min(1.0, limit / len(model.tokenizer.encode(t, truncation=False, verbose=False))) for t in unique]
    np.savez(cache_file(model_name, name), texts=np.array(unique), vectors=vectors, read=read)


def load_vectors() -> dict[str, dict[str, dict]]:
    """Encode what is not cached yet, one process per model, then return text -> vector maps."""
    for name in SETS:
        texts_of(name)          # download once, before the processes start
        jobs = [subprocess.Popen([sys.executable, __file__, "--encode", m, name])
                for m in MODELS if not cache_file(m, name).exists()]
        if any([job.wait() for job in jobs]):
            raise SystemExit("encoding failed")
    out = {}
    for m in MODELS:
        out[m] = {}
        for name in SETS:
            data = np.load(cache_file(m, name))
            out[m][name] = {"vectors": dict(zip(data["texts"].tolist(), data["vectors"])), "read": data["read"]}
    return out


# ---------------------------------------------------------------- metrics

def average_precision(scores: np.ndarray, relevant: np.ndarray) -> float:
    hits = relevant[np.argsort(-scores, kind="stable")] > 0
    return float((np.cumsum(hits) / np.arange(1, len(hits) + 1))[hits].mean())


def ndcg10(scores: np.ndarray, relevant: np.ndarray) -> float:
    ranked = relevant[np.argsort(-scores, kind="stable")].tolist()
    return es.ndcg(ranked, ranked, 10)


def compare(a: np.ndarray, b: np.ndarray, clusters: np.ndarray, rng) -> dict:
    """Mean of a - b with a bootstrap interval that keeps the rows of one cluster together."""
    d, (_, index) = a - b, np.unique(clusters, return_inverse=True)
    total, count = np.bincount(index, d), np.bincount(index)
    draws = rng.integers(len(total), size=(RESAMPLES, len(total)))
    return {"delta": float(d.mean()), "ci95": cm.interval(total[draws].sum(1) / count[draws].sum(1)),
            "better_same_worse": [int((d > 1e-9).sum()), int((abs(d) <= 1e-9).sum()), int((d < -1e-9).sum())]}


def pair_translations(vectors: dict, data: dict) -> np.ndarray:
    """For every Spanish job, the index of the English job it translates."""
    from scipy.optimize import linear_sum_assignment
    en, sp = data["en"], data["es"]
    similarity = sum(np.array([[v["talentclef"]["vectors"][a] @ v["talentclef"]["vectors"][b] for a in en["jobs"]]
                               for b in sp["jobs"]]) for v in vectors.values())
    match = linear_sum_assignment(-similarity)[1]
    if (en["relevant"].sum(1)[match] != sp["relevant"].sum(1)).any():
        raise SystemExit("could not pair the English and Spanish jobs")
    return match


def main() -> None:
    from sklearn.feature_extraction.text import TfidfVectorizer
    vectors, rng, results = load_vectors(), np.random.default_rng(42), {}

    data = talentclef()
    english_of = pair_translations(vectors, data)
    rows = {m: {"map": [], "ndcg10": [], "auc": []} for m in (*MODELS, "TF-IDF")}
    for lang, part in data.items():
        tfidf = TfidfVectorizer(sublinear_tf=True).fit(part["cvs"] + part["jobs"])
        scores = {"TF-IDF": (tfidf.transform(part["jobs"]) @ tfidf.transform(part["cvs"]).T).toarray()}
        for m in MODELS:
            known = vectors[m]["talentclef"]["vectors"]
            scores[m] = np.array([known[t] for t in part["jobs"]]) @ np.array([known[t] for t in part["cvs"]]).T
        for m, s in scores.items():
            for row, relevant in zip(s, part["relevant"]):
                rows[m]["map"].append(average_precision(row, relevant))
                rows[m]["ndcg10"].append(ndcg10(row, relevant))
                rows[m]["auc"].append(cm.auc(row, relevant > 0))
    rows = {m: {k: np.array(v) for k, v in r.items()} for m, r in rows.items()}
    n = len(data["en"]["jobs"])
    subsets = {"talentclef_en": np.arange(n), "talentclef_es": np.arange(n, 2 * n), "talentclef_all": np.arange(2 * n)}
    cluster = np.concatenate([np.arange(n), english_of])
    for name, index in subsets.items():
        results[name] = {k: {m: float(rows[m][k][index].mean()) for m in rows}
                         | {f"FT-{o}": compare(rows["FT"][k][index], rows[o][k][index], cluster[index], rng) for o in ("OG", "TF-IDF")}
                         for k in ("map", "ndcg10", "auc")}

    frame = hzeroxium()
    cvs, first, second = ([" ".join(t.split()) for t in frame[c]] for c in ("cv", "job1", "job2"))
    tfidf = TfidfVectorizer().fit(cvs + first + second)
    dot = lambda a, b: np.asarray(tfidf.transform(a).multiply(tfidf.transform(b)).sum(1)).ravel()  # noqa: E731
    scores = {"TF-IDF": (dot(cvs, first), dot(cvs, second))}
    for m in MODELS:
        known = vectors[m]["hzeroxium"]["vectors"]
        scores[m] = tuple(np.array([float(known[a] @ known[b]) for a, b in zip(cvs, jobs)]) for jobs in (first, second))
    if not (frame["label_cv_job1"] == 1).all():
        raise SystemExit("job1 is expected to match every CV")
    wrong = (frame["label_cv_job2"] == 0).to_numpy()
    groups = np.unique(cvs, return_inverse=True)[1]
    win = {m: (a > b) + 0.5 * (a == b) for m, (a, b) in scores.items()}
    results["hzeroxium"] = {
        "accuracy": {m: float(w[wrong].mean()) for m, w in win.items()}
        | {f"FT-{o}": compare(win["FT"][wrong], win[o][wrong], groups[wrong], rng) for o in ("OG", "TF-IDF")},
        "auc": {m: cm.auc(np.concatenate(s), np.r_[np.ones(len(wrong), bool), ~wrong]) for m, s in scores.items()},
    }

    read = {name: float(np.mean(vectors["FT"][name]["read"])) for name in SETS}
    details = {"talentclef_jobs": n, "talentclef_cvs": len(data["en"]["cvs"]), "hzeroxium_cvs": len(frame),
               "hzeroxium_with_wrong_job": int(wrong.sum()), "share_of_text_read": read}
    OUT.mkdir(exist_ok=True)
    (OUT / "results.json").write_text(json.dumps({"base_model": cm.BASE_MODEL, "base_revision": cm.BASE_REVISION,
                                                  "ft_model": FT_PATH.name, "details": details, "results": results}, indent=1), encoding="utf-8")
    print(json.dumps(details))
    for name, metrics in results.items():
        for k, r in metrics.items():
            line = f"{name:<15} {k:<9}" + "".join(f" {m} {r[m]:.3f}" for m in (*MODELS, "TF-IDF"))
            for o in ("OG", "TF-IDF"):
                if f"FT-{o}" in r:
                    d = r[f"FT-{o}"]
                    line += " | FT-{} {:+.3f} [{:+.3f}, {:+.3f}] {}".format(o, d["delta"], *d["ci95"], d["better_same_worse"])
            print(line)


if __name__ == "__main__":
    if sys.argv[1:2] == ["--encode"]:
        encode(*sys.argv[2:4])
    else:
        main()
