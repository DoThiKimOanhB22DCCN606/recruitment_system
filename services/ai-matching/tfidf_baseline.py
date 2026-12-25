"""Offline TF-IDF + cosine baseline for CV–JD matching.

Input CSV files have cv_text, jd_text, label (or sentence_0, sentence_1,
label), with optional cv_id and jd_id columns for ranking. Labels are 0–3
by default; normalized labels must be declared explicitly for each split.
"""

import argparse
import csv
import json
import math
import unicodedata
from collections import defaultdict
from pathlib import Path

import numpy as np
from scipy.stats import spearmanr
from sklearn.feature_extraction.text import TfidfVectorizer
from sklearn.metrics import (
    accuracy_score,
    classification_report,
    confusion_matrix,
    f1_score,
    ndcg_score,
    precision_score,
    recall_score,
)


LABELS = [0, 1, 2, 3]
LABEL_NAMES = ["Not Relevant", "Low Relevance", "Relevant", "Highly Relevant"]


def normalize(text):
    return " ".join(unicodedata.normalize("NFC", text).split())


def read_pairs(path, label_scale):
    pairs = []
    with path.open(encoding="utf-8-sig", newline="") as source:
        reader = csv.DictReader(source)
        fields = set(reader.fieldnames or [])
        if {"cv_text", "jd_text", "label"} <= fields:
            cv_column, jd_column = "cv_text", "jd_text"
        elif {"sentence_0", "sentence_1", "label"} <= fields:
            cv_column, jd_column = "sentence_0", "sentence_1"
        else:
            raise ValueError(f"{path}: expected cv_text,jd_text,label or sentence_0,sentence_1,label")

        for row_number, row in enumerate(reader, start=2):
            cv = normalize(row.get(cv_column) or "")
            jd = normalize(row.get(jd_column) or "")
            if not cv or not jd:
                raise ValueError(f"{path}:{row_number}: empty CV or JD")
            try:
                value = float(row["label"])
                if label_scale == "normalized":
                    value *= 3
                if not math.isfinite(value) or not 0 <= value <= 3:
                    raise ValueError
                label = round(value)
                if not math.isclose(value, label, abs_tol=1e-6):
                    raise ValueError
            except (ValueError, TypeError):
                raise ValueError(f"{path}:{row_number}: invalid label for scale {label_scale}") from None
            pairs.append({"cv": cv, "jd": jd, "label": label,
                          "cv_id": (row.get("cv_id") or "").strip() or cv,
                          "jd_id": (row.get("jd_id") or "").strip() or jd})
    if not pairs:
        raise ValueError(f"{path}: no data rows")
    return pairs


def cosine_scores(vectorizer, pairs):
    cv_vectors = vectorizer.transform([pair["cv"] for pair in pairs])
    jd_vectors = vectorizer.transform([pair["jd"] for pair in pairs])
    # L2-normalized TF-IDF vectors: row-wise dot product is cosine similarity.
    # Elementwise sparse multiplication avoids constructing an NxN matrix.
    return np.clip(np.asarray(cv_vectors.multiply(jd_vectors).sum(axis=1)).ravel(), 0, 1)


def predict(scores, thresholds):
    return np.searchsorted(thresholds, scores, side="right")


def calibrate_thresholds(scores, labels):
    """Coordinate ascent on dev Macro F1, using three strictly ordered thresholds."""
    # Fixed grid plus representative observed score boundaries. No test data is used.
    grid = np.unique(np.concatenate((np.linspace(0.001, 0.999, 101),
                                     np.quantile(scores, np.linspace(0, 1, 101)))))
    grid = grid[(grid > 0) & (grid < 1)]
    best_thresholds = None
    best_f1 = -1.0

    # Several deterministic starting points reduce dependence on one local optimum.
    for initial in ([0.10, 0.30, 0.50], [0.25, 0.50, 0.75], [0.40, 0.60, 0.80]):
        thresholds = list(initial)
        current = f1_score(labels, predict(scores, thresholds), labels=LABELS,
                           average="macro", zero_division=0)
        for _ in range(20):
            improved = False
            for index in range(3):
                lower = thresholds[index - 1] if index > 0 else 0.0
                upper = thresholds[index + 1] if index < 2 else 1.0
                chosen = thresholds[index]
                for candidate in grid[(grid > lower) & (grid < upper)]:
                    trial = thresholds.copy()
                    trial[index] = float(candidate)
                    value = f1_score(labels, predict(scores, trial), labels=LABELS,
                                     average="macro", zero_division=0)
                    if value > current + 1e-12:
                        current, chosen = value, float(candidate)
                        improved = True
                thresholds[index] = chosen
            if not improved:
                break
        if current > best_f1:
            best_f1, best_thresholds = float(current), thresholds
    return best_thresholds, best_f1


def ranking_metrics(pairs, scores, query_key, k, min_relevant_label):
    """Group by CV for job recommendations, or by JD for applicant rankings."""
    groups = defaultdict(list)
    for pair, score in zip(pairs, scores):
        groups[pair[query_key]].append((pair["label"], float(score)))

    metrics = []
    for items in groups.values():
        if len(items) < 2:
            continue
        labels = np.array([item[0] for item in items])
        values = np.array([item[1] for item in items])
        order = np.argsort(-values, kind="stable")
        relevant = labels[order] >= min_relevant_label
        hits = np.flatnonzero(relevant)
        top_k_hits = int(relevant[:k].sum())
        metrics.append([
            ndcg_score([labels], [values], k=k),
            1.0 / (hits[0] + 1) if len(hits) else 0.0,
            top_k_hits / min(k, len(items)),
            top_k_hits / int(relevant.sum()) if relevant.any() else 0.0,
        ])

    names = [f"ndcg_at_{k}", "mrr", f"precision_at_{k}", f"recall_at_{k}"]
    means = np.mean(metrics, axis=0).tolist() if metrics else [None] * len(names)
    return {"query_count": len(metrics), "singleton_queries_excluded": len(groups) - len(metrics),
            **dict(zip(names, means))}


def evaluate(pairs, scores, thresholds, k, min_relevant_label):
    labels = np.array([pair["label"] for pair in pairs])
    predicted = predict(scores, thresholds)
    matrix = confusion_matrix(labels, predicted, labels=LABELS)
    false_alarms = int(matrix[0, 3])
    silent_rejections = int(matrix[3, 0])
    correlation = (float(spearmanr(labels, scores).statistic)
                   if np.unique(labels).size > 1 and np.unique(scores).size > 1 else None)
    return {
        "accuracy": float(accuracy_score(labels, predicted)),
        "macro_precision": float(precision_score(labels, predicted, labels=LABELS, average="macro", zero_division=0)),
        "macro_recall": float(recall_score(labels, predicted, labels=LABELS, average="macro", zero_division=0)),
        "macro_f1": float(f1_score(labels, predicted, labels=LABELS, average="macro", zero_division=0)),
        "weighted_f1": float(f1_score(labels, predicted, labels=LABELS, average="weighted", zero_division=0)),
        "per_class": classification_report(labels, predicted, labels=LABELS, target_names=LABEL_NAMES,
                                           output_dict=True, zero_division=0),
        "confusion_matrix": matrix.tolist(),
        "spearman_correlation": correlation,
        "false_alarms_0_to_3": false_alarms,
        "silent_rejections_3_to_0": silent_rejections,
        "catastrophic_error_rate": (false_alarms + silent_rejections) / len(labels),
        "candidate_ranking_by_jd": ranking_metrics(pairs, scores, "jd_id", k, min_relevant_label),
        "job_recommendations_by_cv": ranking_metrics(pairs, scores, "cv_id", k, min_relevant_label),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for split in ("train", "dev", "test"):
        parser.add_argument(f"--{split}", type=Path, required=True)
        parser.add_argument(f"--{split}-label-scale", choices=["ordinal", "normalized"], default="ordinal")
    parser.add_argument("--output", type=Path, default=Path("tfidf_results.json"))
    parser.add_argument("--k", type=int, default=10)
    parser.add_argument("--min-relevant-label", type=int, choices=[1, 2, 3], default=2)
    args = parser.parse_args()
    if args.k < 1:
        parser.error("--k must be positive")
    if len({args.train.resolve(), args.dev.resolve(), args.test.resolve()}) != 3:
        parser.error("Provide separate train, dev and test files")

    train = read_pairs(args.train, args.train_label_scale)
    dev = read_pairs(args.dev, args.dev_label_scale)
    test = read_pairs(args.test, args.test_label_scale)

    # Fit the vocabulary/IDF only on unique normalized training documents.
    # Keep accents and technical terms such as SQL, C++, C# and .NET.
    documents = sorted({pair[key] for pair in train for key in ("cv", "jd")})
    vectorizer = TfidfVectorizer(lowercase=True, ngram_range=(1, 2), norm="l2",
                                 token_pattern=r"(?u)\.?\w+(?:[+#]+)?")
    vectorizer.fit(documents)
    dev_scores = cosine_scores(vectorizer, dev)
    thresholds, dev_f1 = calibrate_thresholds(dev_scores, np.array([p["label"] for p in dev]))
    test_scores = cosine_scores(vectorizer, test)

    result = {
        "experiment_name": "TFIDF_cosine_baseline",
        "train_samples": len(train), "dev_samples": len(dev), "test_samples": len(test),
        "training_documents": len(documents), "vocabulary_size": len(vectorizer.vocabulary_),
        "calibrated_thresholds": thresholds, "dev_macro_f1": dev_f1,
        "ranking_min_relevant_label": args.min_relevant_label,
        "ranking_k": args.k,
        "ranking_notes": "Only queries with at least two items; NDCG uses ordinal labels as gains, MRR/precision/recall use the relevance cutoff. Ties in binary ranking metrics preserve input order.",
        **evaluate(test, test_scores, thresholds, args.k, args.min_relevant_label),
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False), encoding="utf-8")
    print(json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
