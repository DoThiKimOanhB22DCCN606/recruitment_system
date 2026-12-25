"""Evaluate the frozen E9 checkpoint on the same dev/test splits as TF-IDF."""

import argparse
import json
from pathlib import Path

import numpy as np
import torch
from sentence_transformers import SentenceTransformer

from tfidf_baseline import calibrate_thresholds, evaluate, read_pairs


def cosine_scores(model, pairs, batch_size):
    # Encode each distinct text once instead of evaluating every pair separately.
    texts = list(dict.fromkeys(pair[key] for pair in pairs for key in ("cv", "jd")))
    print(f"Encoding {len(texts)} unique documents...", flush=True)
    vectors = model.encode(texts, batch_size=batch_size, normalize_embeddings=True,
                           convert_to_numpy=True, show_progress_bar=True)
    indexes = {text: index for index, text in enumerate(texts)}
    cv_indices = [indexes[pair["cv"]] for pair in pairs]
    jd_indices = [indexes[pair["jd"]] for pair in pairs]
    return np.einsum("ij,ij->i", vectors[cv_indices], vectors[jd_indices])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--model", type=Path, default=Path("E9_biencoder_combined"))
    parser.add_argument("--dev", type=Path, required=True)
    parser.add_argument("--test", type=Path, required=True)
    parser.add_argument("--output", type=Path, default=Path("processed dataset/e9_results.json"))
    parser.add_argument("--batch-size", type=int, default=8)
    parser.add_argument("--threads", type=int, default=2)
    parser.add_argument("--k", type=int, default=10)
    parser.add_argument("--min-relevant-label", type=int, choices=[1, 2, 3], default=2)
    args = parser.parse_args()
    if min(args.batch_size, args.threads, args.k) < 1:
        parser.error("batch size, threads and k must be positive")
    if args.dev.resolve() == args.test.resolve():
        parser.error("Use distinct dev and test sets")
    torch.set_num_threads(args.threads)
    dev = read_pairs(args.dev, "ordinal")
    test = read_pairs(args.test, "ordinal")
    model = SentenceTransformer(str(args.model.resolve()), device="cpu", local_files_only=True)
    print(f"Model loaded. Max sequence length: {model.max_seq_length}", flush=True)
    dev_scores = np.clip(cosine_scores(model, dev, args.batch_size), 0, 1)
    thresholds, dev_f1 = calibrate_thresholds(dev_scores, np.array([p["label"] for p in dev]))
    print(f"Calibrated thresholds: {thresholds}", flush=True)
    test_scores = np.clip(cosine_scores(model, test, args.batch_size), 0, 1)
    original_thresholds = json.loads((args.model / "eval_E9_biencoder_combined.json").read_text(encoding="utf-8"))["calibrated_thresholds"]
    result = {
        "experiment_name": "E9_frozen_checkpoint_new_dataset",
        "dev_samples": len(dev), "test_samples": len(test),
        "max_seq_length": model.max_seq_length,
        "calibrated_thresholds": thresholds, "dev_macro_f1": dev_f1,
        "original_thresholds": original_thresholds,
        "ranking_k": args.k, "ranking_min_relevant_label": args.min_relevant_label,
        "evaluation_notes": "Frozen pretrained checkpoint; thresholds recalibrated on the new dev set. Historical training overlap with the new dataset is unknown.",
        **evaluate(test, test_scores, thresholds, args.k, args.min_relevant_label),
        "with_original_thresholds": evaluate(test, test_scores, original_thresholds, args.k, args.min_relevant_label),
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    output = json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False)
    args.output.write_text(output, encoding="utf-8")
    print(output)


if __name__ == "__main__":
    main()
