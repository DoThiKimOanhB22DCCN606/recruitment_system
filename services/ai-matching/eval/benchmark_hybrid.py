"""Does combining E9 with TF-IDF rank better than either alone? Same data and metrics as benchmark.py.

Fixed before looking at results:
  FT+TF    primary: equal weights on z-scores. Scores are standardised per query (per job on TalentCLEF,
           per CV on the seed set) because cosine and TF-IDF have different ranges; HZeroxium has only two
           jobs per CV, so there the scale comes from all pairs.
  RRF      reciprocal rank fusion with the usual k = 60, no weights at all
  FT+TF*   weight on E9 picked on the other jobs only (leave one job out, both languages together)
  OG+TF    control: the same combination with the base model, so a gain can be credited to E9 or not
  TF-128   control: TF-IDF limited to the 128 tokens the models read

The seed set shows the app's own input (parsed CVs, current job texts) but its labels are a draft.

Usage (from services/ai-matching):  python eval/benchmark_hybrid.py     (after benchmark.py; seconds)
"""
from __future__ import annotations

import json

import numpy as np
from scipy.stats import rankdata
from sklearn.feature_extraction.text import TfidfVectorizer

import benchmark as bm
import compare_models as cm
import eval_seed as es

WEIGHTS = np.round(np.linspace(0, 1, 21), 2)        # share of the embedding model
PAIRS = (("FT+TF", "TF-IDF"), ("FT+TF", "FT"), ("FT+TF", "OG+TF"), ("OG+TF", "TF-IDF"), ("TF-128", "FT"),
         ("RRF", "TF-IDF"), ("FT+TF*", "TF-IDF"))


def z(scores: np.ndarray) -> np.ndarray:
    spread = scores.std(-1, keepdims=True)
    return (scores - scores.mean(-1, keepdims=True)) / np.where(spread > 0, spread, 1)


def mix(model: np.ndarray, lexical: np.ndarray, weight: float = 0.5) -> np.ndarray:
    return weight * z(model) + (1 - weight) * z(lexical)


def rrf(*scores: np.ndarray, k: int = 60) -> np.ndarray:
    return sum(1 / (k + rankdata(-s, axis=-1)) for s in scores)


def tfidf_matrix(left: list[str], right: list[str]) -> np.ndarray:
    v = TfidfVectorizer(sublinear_tf=True).fit(left + right)
    return (v.transform(left) @ v.transform(right).T).toarray()


def window(tokenizer, text: str) -> str:
    return tokenizer.decode(tokenizer.encode(text, add_special_tokens=False, truncation=False, verbose=False)[:126])


def cosine(known: dict, left: list[str], right: list[str]) -> np.ndarray:
    return np.array([known[t] for t in left]) @ np.array([known[t] for t in right]).T


def summarise(rows: dict[str, np.ndarray], clusters: np.ndarray, rng, pairs=PAIRS) -> dict:
    return {"mean": {m: float(np.nanmean(v)) for m, v in rows.items()},
            "delta": {f"{a} - {b}": bm.compare(rows[a], rows[b], clusters, rng) for a, b in pairs if a in rows and b in rows}}


def main() -> None:
    from transformers import AutoTokenizer
    tokenizer = AutoTokenizer.from_pretrained(str(bm.FT_PATH))
    vectors, rng, out = bm.load_vectors(), np.random.default_rng(42), {}

    # --- TalentCLEF: rank 472 CVs for each job
    data = bm.talentclef()
    n = len(data["en"]["jobs"])
    cluster = np.concatenate([np.arange(n), bm.pair_translations(vectors, data)])
    blocks = []         # per language: (scores by method, relevance)
    for part in data.values():
        s = {m: cosine(vectors[m]["talentclef"]["vectors"], part["jobs"], part["cvs"]) for m in bm.MODELS}
        s["TF-IDF"] = tfidf_matrix(part["jobs"], part["cvs"])
        s["TF-128"] = tfidf_matrix([window(tokenizer, t) for t in part["jobs"]], [window(tokenizer, t) for t in part["cvs"]])
        s |= {"FT+TF": mix(s["FT"], s["TF-IDF"]), "OG+TF": mix(s["OG"], s["TF-IDF"]), "RRF": rrf(s["FT"], s["TF-IDF"])}
        blocks.append((s, part["relevant"]))

    def per_job(metric, pick) -> np.ndarray:
        return np.array([metric(row, rel) for s, relevant in blocks for row, rel in zip(pick(s), relevant)])

    curve = {m: np.array([per_job(bm.average_precision, lambda s: mix(s[m], s["TF-IDF"], w)) for w in WEIGHTS]) for m in bm.MODELS}
    chosen = np.array([WEIGHTS[curve["FT"][:, cluster != c].mean(1).argmax()] for c in cluster])
    for key, metric in (("map", bm.average_precision), ("ndcg10", bm.ndcg10)):
        rows = {m: per_job(metric, lambda s: s[m]) for m in blocks[0][0]}
        by_weight = {w: per_job(metric, lambda s: mix(s["FT"], s["TF-IDF"], w)) for w in np.unique(chosen)}
        rows["FT+TF*"] = np.array([by_weight[w][i] for i, w in enumerate(chosen)])
        for name, index in (("en", slice(0, n)), ("es", slice(n, None)), ("all", slice(None))):
            out[f"talentclef_{name}_{key}"] = summarise({m: v[index] for m, v in rows.items()}, cluster[index], rng)
    out["talentclef_weight_curve"] = {"weights": WEIGHTS.tolist(), **{m: c.mean(1).tolist() for m, c in curve.items()},
                                      "chosen_without_the_tested_job": sorted(set(chosen.tolist()))}

    # --- HZeroxium: the matching job against the wrong one
    frame = bm.hzeroxium()
    cvs, first, second = ([" ".join(t.split()) for t in frame[c]] for c in ("cv", "job1", "job2"))
    v = TfidfVectorizer().fit(cvs + first + second)
    pairs = {"TF-IDF": np.concatenate([np.asarray(v.transform(cvs).multiply(v.transform(j)).sum(1)).ravel() for j in (first, second)])}
    for m in bm.MODELS:
        known = vectors[m]["hzeroxium"]["vectors"]
        pairs[m] = np.array([float(known[a] @ known[b]) for j in (first, second) for a, b in zip(cvs, j)])
    pairs |= {"FT+TF": mix(pairs["FT"], pairs["TF-IDF"]), "OG+TF": mix(pairs["OG"], pairs["TF-IDF"])}
    wrong = (frame["label_cv_job2"] == 0).to_numpy()
    groups = np.unique(cvs, return_inverse=True)[1][wrong]
    wins = {}
    for m, s in pairs.items():
        a, b = s[:len(cvs)][wrong], s[len(cvs):][wrong]
        wins[m] = (a > b) + 0.5 * (a == b)
    out["hzeroxium_accuracy"] = summarise(wins, groups, rng)

    # --- Seed set: rank the app's 25 jobs for each parsed CV
    from sentence_transformers import SentenceTransformer
    jobs, labels = es.load("seed_jobs_current.json"), es.load("seed_labels.json")
    ids = [j["id"] for j in jobs]
    es._JOB_LEVELS.update({j["id"]: j["level"] for j in jobs})
    by_pair, cv_ids = es.grades(labels, ids), list(labels["cvs"])
    grade = np.array([[by_pair[(c, j)] for j in ids] for c in cv_ids])
    people = np.array([labels["cvs"][c]["name"] for c in cv_ids])
    parsed, texts = cm.cv_texts(labels), [" ".join(j["text"].split()) for j in jobs]
    left = [parsed[c] for c in cv_ids]
    s = {"TF-IDF": tfidf_matrix(left, texts)}
    for m, model in (("OG", SentenceTransformer(cm.BASE_MODEL, revision=cm.BASE_REVISION)), ("FT", SentenceTransformer(str(bm.FT_PATH)))):
        e = model.encode(left + texts, normalize_embeddings=True)
        s[m] = (e[:len(left)] @ e[len(left):].T).astype(float)
    s |= {"FT+TF": mix(s["FT"], s["TF-IDF"]), "OG+TF": mix(s["OG"], s["TF-IDF"]), "RRF": rrf(s["FT"], s["TF-IDF"])}
    ranked = {m: cm.per_cv_ranking(x, grade) for m, x in s.items()}
    for key in ("ndcg10", "auc_per_cv"):
        out[f"seed_{key}"] = summarise({m: r[key] for m, r in ranked.items()}, people, rng)
    no_legacy = [i for i, j in enumerate(ids) if j > 1000]      # jobs 1-3 are short leftovers in English
    reduced = {m: x[:, no_legacy] for m, x in s.items() if m in ("OG", "FT", "TF-IDF")}
    reduced |= {f"{m}+TF": mix(reduced[m], reduced["TF-IDF"]) for m in bm.MODELS}
    out["seed_ndcg10_without_legacy_jobs"] = summarise({m: cm.per_cv_ranking(x, grade[:, no_legacy])["ndcg10"] for m, x in reduced.items()}, people, rng)

    (bm.OUT / "hybrid.json").write_text(json.dumps(out, indent=1), encoding="utf-8")
    for name, r in out.items():
        if "mean" not in r:
            print(name, {k: np.round(x, 3).tolist() for k, x in r.items()})
            continue
        print(name, " ".join(f"{m} {x:.3f}" for m, x in r["mean"].items()))
        for pair, d in r["delta"].items():
            print("    {:<16} {:+.3f} [{:+.3f}, {:+.3f}] {}".format(pair, d["delta"], *d["ci95"], d["better_same_worse"]))


if __name__ == "__main__":
    main()
