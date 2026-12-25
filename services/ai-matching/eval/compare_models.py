"""Compare the fine-tuned bi-encoder (FT, E9) with the base model it was trained from (OG).

Both models get the same CV text (variant C, what the system sends), the same job text and the same
128-token limit. TF-IDF is a simple baseline.

- Ranking metrics use the raw cosine, so they do not depend on thresholds.
- Level metrics need thresholds. E9's shipped ones do not fit another model's cosine range, so each
  model gets its own, chosen the same way: maximise macro-F1 on every other person, then apply to the
  person left out.
- Confidence intervals: paired bootstrap over people (one person has three CVs, kept together).

Labels are the DRAFT ones of seed_labels.json, so results are preliminary.

Usage (from services/ai-matching):  python eval/compare_models.py [--jobs seed_jobs.json] [--skip-jobs 1 2 3]
"""
from __future__ import annotations

import argparse
import itertools
import json
from collections import defaultdict
from pathlib import Path

import numpy as np
from scipy.stats import rankdata

import eval_seed as es

BASE_MODEL = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
BASE_REVISION = "e8f8c211226b894fcb81acc59f3b34ba3efd5f42"      # the revision named in E9's model card
SHIPPED = np.array(es.THRESHOLDS)
GRID_STEPS = 50
RESAMPLES = 5000


def cv_texts(labels: dict) -> dict[str, str]:
    out = {}
    for cv_id, cv in labels["cvs"].items():
        pdf = (es.REPO / "infra" / "minio" / "cvs" / cv["file"]).read_bytes()
        out[cv_id] = " ".join(es.SEPARATOR.join(s["text"] for s in es.parsed(pdf, cv["name"])).split())
    return out


def auc(scores: np.ndarray, positive: np.ndarray) -> float:
    n_pos, n_neg = positive.sum(), (~positive).sum()
    if not n_pos or not n_neg:
        return float("nan")
    return float((rankdata(scores)[positive].sum() - n_pos * (n_pos + 1) / 2) / (n_pos * n_neg))


def per_cv_ranking(scores: np.ndarray, grade: np.ndarray) -> dict[str, np.ndarray]:
    rows = defaultdict(list)
    for s, g in zip(scores, grade):
        ranked = g[np.argsort(-s, kind="stable")].tolist()
        rows["ndcg10"].append(es.ndcg(ranked, ranked, 10))
        rows["ndcg3"].append(es.ndcg(ranked, ranked, 3))
        rows["p5"].append(sum(x >= 2 for x in ranked[:5]) / 5)
        first = next((i for i, x in enumerate(ranked) if x >= 2), None)
        rows["mrr"].append(1 / (first + 1) if first is not None else 0.0)
        rows["auc_per_cv"].append(auc(s, g >= 2))
    return {k: np.array(v) for k, v in rows.items()}


def job_spearman(scores: np.ndarray, grade: np.ndarray) -> float:
    rho = [es.spearman(scores[:, j].tolist(), grade[:, j].tolist())
           for j in range(grade.shape[1]) if len(set(grade[:, j])) > 1]
    return es.mean(rho)


def macro_f1(confusion: np.ndarray) -> np.ndarray:
    """Macro-F1 of (..., 4, 4) confusion matrices, rows = true grade."""
    tp = np.diagonal(confusion, axis1=-2, axis2=-1)
    total = confusion.sum(-1) + confusion.sum(-2)
    return np.where(total > 0, 2 * tp / np.maximum(total, 1), 0.0).mean(-1)


def fit_thresholds(scores: np.ndarray, grade: np.ndarray) -> np.ndarray:
    s, g = scores.ravel(), grade.ravel()
    grid = np.linspace(s.min(), s.max(), GRID_STEPS + 2)[1:-1]
    # below[c, k] = pairs of true grade c scoring under grid[k]
    below = np.array([[((g == c) & (s < t)).sum() for t in grid] for c in range(4)])
    totals = np.array([(g == c).sum() for c in range(4)])
    triples = np.array(list(itertools.combinations(range(len(grid)), 3)))
    edges = np.stack([np.zeros((4, len(triples)), int), *(below[:, triples[:, i]] for i in range(3)),
                      np.repeat(totals[:, None], len(triples), 1)])
    confusion = np.moveaxis(np.diff(edges, axis=0), (0, 1, 2), (2, 1, 0))
    return grid[triples[macro_f1(confusion).argmax()]]


def levels(scores: np.ndarray, thresholds: np.ndarray) -> np.ndarray:
    return (scores[..., None] >= thresholds).sum(-1)


def out_of_person_levels(scores: np.ndarray, grade: np.ndarray, people: np.ndarray) -> np.ndarray:
    out = np.zeros_like(grade)
    for person in np.unique(people):
        held = people == person
        out[held] = levels(scores[held], fit_thresholds(scores[~held], grade[~held]))
    return out


def per_cv_levels(level: np.ndarray, grade: np.ndarray) -> dict[str, np.ndarray]:
    confusion = np.array([[[((g == t) & (p == q)).sum() for q in range(4)] for t in range(4)]
                          for g, p in zip(grade, level)])
    shown = level >= 1
    return {
        "confusion": confusion,
        "leak": np.array([(g[s] == 0).mean() if s.any() else 0.0 for g, s in zip(grade, shown)]),
        "hidden": np.array([(~s[g >= 2]).mean() for g, s in zip(grade, shown)]),
        "shown": shown.sum(1).astype(float),
    }


def interval(samples: np.ndarray) -> list[float]:
    return [float(x) for x in np.nanpercentile(samples, [2.5, 97.5])]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--jobs", default="seed_jobs_current.json")
    parser.add_argument("--ft", default=str(es.REPO / "E9_biencoder_combined"))
    parser.add_argument("--skip-jobs", type=int, nargs="*", default=[], help="job ids to leave out")
    parser.add_argument("--json", help="write all numbers to this file")
    args = parser.parse_args()

    from sentence_transformers import SentenceTransformer
    from sklearn.feature_extraction.text import TfidfVectorizer

    jobs, labels = [j for j in es.load(args.jobs) if j["id"] not in args.skip_jobs], es.load("seed_labels.json")
    job_ids = [j["id"] for j in jobs]
    es._JOB_LEVELS.update({j["id"]: j["level"] for j in jobs})
    by_pair = es.grades(labels, job_ids)
    cv_ids = list(labels["cvs"])
    grade = np.array([[by_pair[(c, j)] for j in job_ids] for c in cv_ids])
    people = np.array([labels["cvs"][c]["name"] for c in cv_ids])
    texts = cv_texts(labels)
    cvs, job_texts = [texts[c] for c in cv_ids], [" ".join(j["text"].split()) for j in jobs]

    models = {"OG": SentenceTransformer(BASE_MODEL, revision=BASE_REVISION), "FT": SentenceTransformer(args.ft)}
    info = {}
    for name, model in models.items():
        tokens = [len(model.tokenizer.encode(t, truncation=False)) for t in cvs + job_texts]
        info[name] = {"max_seq_length": model.max_seq_length, "tokens": tokens}
    if info["OG"] != info["FT"]:
        raise SystemExit("the two models do not read the same input: " + str({k: v["max_seq_length"] for k, v in info.items()}))
    limit = info["FT"]["max_seq_length"]
    cut = [sum(n > limit for n in part) for part in (info["FT"]["tokens"][:len(cvs)], info["FT"]["tokens"][len(cvs):])]

    scores = {}
    for name, model in models.items():
        vectors = model.encode(cvs + job_texts, normalize_embeddings=True)
        scores[name] = (vectors[:len(cvs)] @ vectors[len(cvs):].T).astype(float)
    tfidf = TfidfVectorizer(ngram_range=(1, 2), sublinear_tf=True, token_pattern=r"[^\s,;:()]+").fit(cvs + job_texts)
    scores["TF-IDF"] = (tfidf.transform(cvs) @ tfidf.transform(job_texts).T).toarray()

    # --- Point estimates
    ranking = {m: per_cv_ranking(s, grade) for m, s in scores.items()}
    level = {m: per_cv_levels(out_of_person_levels(s, grade, people), grade) for m, s in scores.items()}
    shipped = {m: per_cv_levels(levels(scores[m], SHIPPED), grade) for m in ("OG", "FT")}
    results = {}
    for m, s in scores.items():
        results[m] = {k: float(np.nanmean(v)) for k, v in ranking[m].items()}
        results[m] |= {"auc_pooled": auc(s.ravel(), grade.ravel() >= 2), "spearman_per_job": job_spearman(s, grade)}
        results[m] |= {"macro_f1": float(macro_f1(level[m]["confusion"].sum(0))),
                       **{k: float(level[m][k].mean()) for k in ("leak", "hidden", "shown")}}
        results[m]["mean_cosine_by_grade"] = [float(s[grade == g].mean()) for g in range(4)]
        results[m]["confusion"] = level[m]["confusion"].sum(0).tolist()
        results[m]["thresholds_all_data"] = fit_thresholds(s, grade).tolist()

    # --- Paired bootstrap over people
    rng = np.random.default_rng(42)
    names = np.unique(people)
    members = [np.flatnonzero(people == p) for p in names]
    draws = [np.concatenate([members[i] for i in rng.integers(len(names), size=len(names))]) for _ in range(RESAMPLES)]
    deltas = {}
    for other in ("OG", "TF-IDF"):
        diff = {}
        for k in ranking["FT"]:
            d = ranking["FT"][k] - ranking[other][k]
            diff[k] = {"delta": float(np.nanmean(d)), "ci95": interval(np.array([np.nanmean(d[i]) for i in draws])),
                       "better_same_worse": [int((d > 1e-9).sum()), int((abs(d) <= 1e-9).sum()), int((d < -1e-9).sum())]}
        for k in ("leak", "hidden", "shown"):
            d = level["FT"][k] - level[other][k]
            diff[k] = {"delta": float(d.mean()), "ci95": interval(np.array([d[i].mean() for i in draws]))}
        a, b = level["FT"]["confusion"], level[other]["confusion"]
        f1 = np.array([macro_f1(a[i].sum(0)) - macro_f1(b[i].sum(0)) for i in draws])
        diff["macro_f1"] = {"delta": results["FT"]["macro_f1"] - results[other]["macro_f1"], "ci95": interval(f1)}
        pooled = np.array([auc(scores["FT"][i].ravel(), grade[i].ravel() >= 2)
                           - auc(scores[other][i].ravel(), grade[i].ravel() >= 2) for i in draws[:2000]])
        diff["auc_pooled"] = {"delta": results["FT"]["auc_pooled"] - results[other]["auc_pooled"], "ci95": interval(pooled)}
        rho = np.array([job_spearman(scores["FT"][i], grade[i]) - job_spearman(scores[other][i], grade[i])
                        for i in draws[:300]])
        diff["spearman_per_job"] = {"delta": results["FT"]["spearman_per_job"] - results[other]["spearman_per_job"],
                                    "ci95": interval(rho)}
        deltas[f"FT-{other}"] = diff

    # --- Does the verdict depend on the debatable part of the draft labels?
    relabelled = {
        "adjacent families count as 0": np.where(np.array([[labels["cvs"][c]["family"] == labels["jobs"][str(j)]
                                                             for j in job_ids] for c in cv_ids]), grade, 0),
        "seniority ignored (3 becomes 2)": np.minimum(grade, 2),
    }
    sensitivity = {}
    for name, g in relabelled.items():
        a, b = (per_cv_ranking(scores[m], g)["ndcg10"] for m in ("FT", "OG"))
        d = a - b
        sensitivity[name] = {"FT": float(np.nanmean(a)), "OG": float(np.nanmean(b)),
                             "ci95": interval(np.array([np.nanmean(d[i]) for i in draws]))}

    # --- Pairs the two models rank most differently
    position = {m: rankdata(-scores[m], axis=1) for m in ("OG", "FT")}
    gap = position["OG"] - position["FT"]
    disagreements = [{"cv": f"{labels['cvs'][cv_ids[c]]['name']} ({labels['cvs'][cv_ids[c]]['family']})",
                      "job": jobs[j]["title"], "grade": int(grade[c, j]),
                      "rank_OG": int(position["OG"][c, j]), "rank_FT": int(position["FT"][c, j])}
                     for c, j in (np.unravel_index(i, gap.shape) for i in np.argsort(-abs(gap), axis=None)[:20])]

    # --- Report
    print(f"{len(cvs)} CVs from {len(names)} people x {len(jobs)} jobs ({args.jobs}); labels: DRAFT")
    print(f"longer than {limit} tokens: {cut[0]}/{len(cvs)} CVs, {cut[1]}/{len(jobs)} jobs\n")
    print("| Metric | OG | FT | TF-IDF | FT - OG [95% CI] | FT - TF-IDF [95% CI] |\n|---|---|---|---|---|---|")
    for k in ("ndcg10", "ndcg3", "p5", "mrr", "auc_per_cv", "auc_pooled", "spearman_per_job", "macro_f1", "leak", "hidden", "shown"):
        cells = [f"{results[m][k]:.3f}" for m in ("OG", "FT", "TF-IDF")]
        cells += ["{:+.3f} [{:+.3f}, {:+.3f}]".format(deltas[d][k]["delta"], *deltas[d][k]["ci95"]) for d in deltas]
        print(f"| {k} | " + " | ".join(cells) + " |")
    print("\nCVs where FT is better/same/worse than OG:",
          {k: v["better_same_worse"] for k, v in deltas["FT-OG"].items() if "better_same_worse" in v})
    for m in scores:
        print(f"{m}: mean cosine by grade {np.round(results[m]['mean_cosine_by_grade'], 3).tolist()}, "
              f"own thresholds {np.round(results[m]['thresholds_all_data'], 3).tolist()}, confusion {results[m]['confusion']}")
    for m, r in shipped.items():
        print(f"{m} with E9's shipped thresholds: macro_f1 {macro_f1(r['confusion'].sum(0)):.3f}, "
              f"leak {r['leak'].mean():.3f}, hidden {r['hidden'].mean():.3f}, shown {r['shown'].mean():.1f}")
    print("\nNDCG@10 with other label choices:")
    for name, r in sensitivity.items():
        print(f"  {name}: OG {r['OG']:.3f}, FT {r['FT']:.3f}, difference CI [{r['ci95'][0]:+.3f}, {r['ci95'][1]:+.3f}]")
    print("\nLargest rank disagreements:")
    for d in disagreements:
        print(f"  grade {d['grade']}  OG #{d['rank_OG']:<2} FT #{d['rank_FT']:<2} {d['cv']} -> {d['job']}")

    if args.json:
        Path(args.json).write_text(json.dumps({
            "jobs_file": args.jobs, "skipped_jobs": args.skip_jobs, "base_revision": BASE_REVISION, "labels": "DRAFT", "results": results,
            "deltas": deltas, "sensitivity": sensitivity, "disagreements": disagreements,
        }, ensure_ascii=False, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
