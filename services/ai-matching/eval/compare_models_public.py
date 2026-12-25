"""Compare the fine-tuned bi-encoder (FT, E9) with its base model (OG) on a public English dataset.

Dataset: huggingface.co/datasets/facehuggerapoorv/resume-jd-match (No Fit / Potential Fit / Good Fit).
Each row is a prompt holding one job description and one resume; they are split apart here.
Thresholds are chosen on the train split, separately for each model, and every number is reported on
the test split. Confidence intervals: paired bootstrap over job descriptions.

This is not the app's input: resumes are raw text instead of cv_parser output, all in English.
  first   the first 128 tokens of each text, which is all the models read of a long text
  chunks  every 128-token piece encoded, then averaged, so the whole text counts (not what the app does)

Usage (from services/ai-matching):  python eval/compare_models_public.py [--mode chunks] [--json OUT]
"""
from __future__ import annotations

import argparse
import itertools
import json
import re
from pathlib import Path

import numpy as np

import compare_models as cm
import eval_seed as es

DATASET, DATASET_REVISION = "facehuggerapoorv/resume-jd-match", "bfab7acecac062628b39e0dd0c59e72d675edc9c"
LABELS = {"No Fit": 0, "Potential Fit": 1, "Good Fit": 2}
ROW = re.compile(r"job description <<(.*?)>>.{0,80}?resume.{0,20}?<<(.*)>>", re.DOTALL | re.IGNORECASE)
MIN_RESUMES = 5         # ranking metrics need several resumes for the same job
RESAMPLES = 1000


def load(split: str) -> tuple[list[str], list[str], np.ndarray]:
    import pandas as pd
    from huggingface_hub import hf_hub_download
    frame = pd.read_parquet(hf_hub_download(DATASET, f"data/{split}-00000-of-00001.parquet",
                                            repo_type="dataset", revision=DATASET_REVISION))
    rows = [ROW.search(text) for text in frame["text"]]
    if None in rows:
        raise SystemExit(f"{rows.count(None)} {split} rows do not have the expected format")
    clean = lambda s: " ".join(s.split())  # noqa: E731
    return [clean(r[1]) for r in rows], [clean(r[2]) for r in rows], frame["label"].map(LABELS).to_numpy()


def encode(model, texts: list[str], mode: str) -> dict[str, np.ndarray]:
    unique = list(dict.fromkeys(texts))
    if mode == "first":
        # Later characters cannot reach the 128-token window; cutting them only saves tokenizer time.
        return dict(zip(unique, model.encode([t[:3000] for t in unique], normalize_embeddings=True, batch_size=64)))
    size, pieces, owner = model.max_seq_length - 2, [], []
    for i, text in enumerate(unique):
        ids = model.tokenizer.encode(text, add_special_tokens=False, truncation=False, verbose=False)
        parts = [model.tokenizer.decode(ids[k:k + size]) for k in range(0, len(ids), size)]
        pieces += parts
        owner += [i] * len(parts)
    vectors, owner = model.encode(pieces, normalize_embeddings=True, batch_size=64), np.array(owner)
    means = [vectors[owner == i].mean(0) for i in range(len(unique))]
    return {t: v / np.linalg.norm(v) for t, v in zip(unique, means)}


def confusion(level: np.ndarray, grade: np.ndarray) -> np.ndarray:
    return np.bincount(grade * 3 + level, minlength=9).reshape(3, 3)


def fit_thresholds(scores: np.ndarray, grade: np.ndarray) -> np.ndarray:
    grid = np.quantile(scores, np.linspace(0.01, 0.99, 60))
    return max((np.array(pair) for pair in itertools.combinations(grid, 2)),
               key=lambda t: cm.macro_f1(confusion(cm.levels(scores, t), grade)))


def ranking(scores: np.ndarray, grade: np.ndarray, groups: list[np.ndarray]) -> dict[str, np.ndarray]:
    rows = {"ndcg10": [], "auc_per_job": [], "spearman_per_job": []}
    for g in groups:
        s, y = scores[g], grade[g]
        ranked = y[np.argsort(-s, kind="stable")].tolist()
        rows["ndcg10"].append(es.ndcg(ranked, ranked, 10))
        rows["auc_per_job"].append(cm.auc(s, y >= 1))
        rows["spearman_per_job"].append(es.spearman(s.tolist(), y.tolist()))
    return {k: np.array(v) for k, v in rows.items()}


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--mode", choices=("first", "chunks"), default="first")
    parser.add_argument("--ft", default=str(es.REPO / "E9_biencoder_combined"))
    parser.add_argument("--json")
    args = parser.parse_args()

    from sentence_transformers import SentenceTransformer
    from sklearn.feature_extraction.text import TfidfVectorizer

    data = {split: load(split) for split in ("train", "test")}
    jd, cv, grade = data["test"]
    models = {"OG": SentenceTransformer(cm.BASE_MODEL, revision=cm.BASE_REVISION), "FT": SentenceTransformer(args.ft)}
    scores = {}
    for name, model in models.items():
        vectors = encode(model, [t for split in data.values() for part in split[:2] for t in part], args.mode)
        scores[name] = {k: np.array([float(vectors[a] @ vectors[b]) for a, b in zip(j, c)]) for k, (j, c, _) in data.items()}
    tfidf = TfidfVectorizer(sublinear_tf=True, stop_words="english").fit(set(data["train"][0]) | set(data["train"][1]))
    scores["TF-IDF"] = {k: np.asarray(tfidf.transform(j).multiply(tfidf.transform(c)).sum(1)).ravel()
                        for k, (j, c, _) in data.items()}

    jobs = {t: i for i, t in enumerate(dict.fromkeys(jd))}
    job_of = np.array([jobs[t] for t in jd])
    rows_of = [np.flatnonzero(job_of == i) for i in range(len(jobs))]
    groups = [r for r in rows_of if len(r) >= MIN_RESUMES and len(set(grade[r])) > 1]

    level = {m: cm.levels(s["test"], fit_thresholds(s["train"], data["train"][2])) for m, s in scores.items()}
    rank = {m: ranking(s["test"], grade, groups) for m, s in scores.items()}
    results = {}
    for m, s in scores.items():
        c = confusion(level[m], grade)
        results[m] = {k: float(np.nanmean(v)) for k, v in rank[m].items()} | {
            "auc_any_fit": cm.auc(s["test"], grade >= 1), "auc_good_vs_no": cm.auc(s["test"][grade != 1], grade[grade != 1] == 2),
            "macro_f1": float(cm.macro_f1(c)), "accuracy": float(np.trace(c) / c.sum()), "confusion": c.tolist(),
            "mean_score_by_grade": [float(s["test"][grade == g].mean()) for g in range(3)]}

    rng = np.random.default_rng(42)
    draws = [np.concatenate([rows_of[i] for i in rng.integers(len(rows_of), size=len(rows_of))]) for _ in range(RESAMPLES)]
    group_draws = [rng.integers(len(groups), size=len(groups)) for _ in range(RESAMPLES)]

    def pooled(m: str, i: np.ndarray) -> dict[str, float]:
        s, g, c = scores[m]["test"][i], grade[i], confusion(level[m][i], grade[i])
        return {"auc_any_fit": cm.auc(s, g >= 1), "auc_good_vs_no": cm.auc(s[g != 1], g[g != 1] == 2),
                "macro_f1": float(cm.macro_f1(c)), "accuracy": float(np.trace(c) / c.sum())}

    sampled = {m: [pooled(m, i) for i in draws] for m in scores}
    deltas = {}
    for other in ("OG", "TF-IDF"):
        diff = {}
        for k in rank["FT"]:
            d = rank["FT"][k] - rank[other][k]
            diff[k] = {"delta": float(np.nanmean(d)), "ci95": cm.interval(np.array([np.nanmean(d[i]) for i in group_draws]))}
        for k in sampled["FT"][0]:
            diff[k] = {"delta": results["FT"][k] - results[other][k],
                       "ci95": cm.interval(np.array([a[k] - b[k] for a, b in zip(sampled["FT"], sampled[other])]))}
        deltas[f"FT-{other}"] = diff

    tokens = [len(models["FT"].tokenizer.encode(t, truncation=False, verbose=False)) for t in dict.fromkeys(cv)]
    seen = {name: set(data["train"][part]) for part, name in enumerate(("jobs", "resumes"))}
    overlap = {"jobs": float(np.mean([t in seen["jobs"] for t in jobs])),
               "resumes": float(np.mean([t in seen["resumes"] for t in set(cv)])),
               "pairs": float(np.mean([p in set(zip(*data["train"][:2])) for p in zip(jd, cv)][:200]))}
    print(f"mode {args.mode}: {len(grade)} test pairs, {len(jobs)} jobs ({len(groups)} usable for ranking), {len(set(cv))} resumes")
    print(f"resume length: median {int(np.median(tokens))} tokens, share of it inside the window {np.mean([min(1, 126 / n) for n in tokens]):.0%}")
    print("test texts also in train: " + ", ".join(f"{k} {v:.0%}" for k, v in overlap.items()))
    print(f"always answering 'No Fit' gives accuracy {np.mean(grade == 0):.3f}\n")
    print("| Metric | OG | FT | TF-IDF | FT - OG [95% CI] | FT - TF-IDF [95% CI] |\n|---|---|---|---|---|---|")
    for k in ("ndcg10", "auc_per_job", "spearman_per_job", "auc_any_fit", "auc_good_vs_no", "macro_f1", "accuracy"):
        cells = [f"{results[m][k]:.3f}" for m in ("OG", "FT", "TF-IDF")]
        cells += ["{:+.3f} [{:+.3f}, {:+.3f}]".format(deltas[d][k]["delta"], *deltas[d][k]["ci95"]) for d in deltas]
        print(f"| {k} | " + " | ".join(cells) + " |")
    for m, r in results.items():
        print(f"{m}: mean score by grade {np.round(r['mean_score_by_grade'], 3).tolist()}, confusion {r['confusion']}")
    if args.json:
        Path(args.json).write_text(json.dumps({"dataset": DATASET, "revision": DATASET_REVISION, "mode": args.mode,
                                               "overlap_with_train": overlap, "results": results, "deltas": deltas},
                                              indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
