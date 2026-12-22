"""Offline evaluation of candidate-text variants on the seeded CVs and jobs.

Compares what the model is given as the candidate text:
  P      profile text (the old input, exported once from candidate-service)
  R      raw PDF text in extraction order
  C      parsed CV: the scored sections (cv_parser.MODEL_SECTIONS) in priority order, skills capped at
         cv_parser.MAX_SKILLS -- exactly what the system sends
  C-full C with every section, including experience details and projects
  C+L    C with training-style field prefixes ("Role: ...", "Skills: ...")
  C-s<N> C with the skills section capped at N items instead (C-sall: no cap)

Usage (from services/ai-matching):  python eval/eval_seed.py [--model PATH] [--detail VARIANT]

Labels in seed_labels.json are a DRAFT generated from role families; numbers are only as good
as those labels.
"""
from __future__ import annotations

import argparse
import json
import math
import os
import sys
from pathlib import Path

import pymupdf

HERE = Path(__file__).resolve().parent
SERVICE = HERE.parent
REPO = SERVICE.parent.parent
sys.path.insert(0, str(SERVICE))

import cv_parser  # noqa: E402

THRESHOLDS = (0.6327, 0.7639, 0.8506)
LEVELS = ("INTERN", "JUNIOR", "MID", "SENIOR")
SEPARATOR = ". "
PREFIXES = {
    "headline": "Role", "skills": "Skills", "experienceTitles": "Experience", "education": "Education",
    "summary": "Summary", "experienceDetails": "Experience details", "projects": "Projects",
    "educationDetails": "Education details", "skillDetails": "Skill details",
    "certifications": "Certifications", "languages": "Languages", "other": "Other", "content": "CV",
}
KEY_SECTIONS = ("headline", "skills", "experienceTitles")

# Expectations from README.md ("What each candidate should see at the top"), using the system's
# rules: jobs already applied to are hidden and only level >= 1 is shown.
EXPECTED_TOP = {
    "91001": 91106,  # candidate@ (junior Java)
    "91003": 91116,  # candidate3@ (React)
    "91004": 91103,  # candidate4@ (QA)
    "91011": 91106,  # ai.giang
    "91012": 91106,  # ai.hoa (CV lists Java and Spring Boot; Kotlin Backend Developer is 4th)
    "91015": 91108,  # ai.mai
    "91016": 91117,  # ai.nam
    "91018": 91115,  # ai.phuc
    "91019": 91114,  # ai.quynh
}
ONLY_SHOWN = {"91017": [91112, 91118]}     # ai.oanh: the sales job, then only Digital Marketing (level 1)
NOT_RELEVANT_ON = {91001: ["91016", "91017"]}  # designer and sales on Junior Java Developer
EXPIRED_JOB = 91121


def load(name: str):
    return json.loads((HERE / name).read_text(encoding="utf-8"))


def grades(labels: dict, job_ids: list[int]) -> dict[tuple[str, int], int]:
    adjacent = {}
    for a, b, g in labels["adjacent"]:
        adjacent[(a, b)] = adjacent[(b, a)] = g
    out = {}
    for cv_id, cv in labels["cvs"].items():
        for job_id in job_ids:
            family = labels["jobs"][str(job_id)]
            override = labels["overrides"].get(f"{cv_id}:{job_id}")
            if override is not None:
                grade = override
            elif family == cv["family"]:
                grade = 3 if job_level(job_id) == cv["level"] else 2
            else:
                grade = adjacent.get((cv["family"], family), 0)
            out[(cv_id, job_id)] = grade
    return out


_JOB_LEVELS: dict[int, str] = {}


def job_level(job_id: int) -> str:
    return _JOB_LEVELS[job_id]


def raw_text(pdf: bytes) -> str:
    with pymupdf.open(stream=pdf, filetype="pdf") as doc:
        return " ".join(" ".join(page.get_text().split()) for page in list(doc)[:cv_parser.MAX_PAGES])


def parsed(pdf: bytes, name: str, max_skills: int | None = cv_parser.MAX_SKILLS,
           include_all: bool = False) -> list[dict]:
    saved = cv_parser.MAX_SKILLS
    cv_parser.MAX_SKILLS = max_skills
    try:
        result = cv_parser.parse_cv(pdf, name)
    finally:
        cv_parser.MAX_SKILLS = saved
    if result["status"] != cv_parser.STATUS_OK:
        raise SystemExit(f"{name}: parser says {result['reason']}")
    return [s for s in result["sections"] if s["scored"] or include_all]


def build_variants(labels: dict, profile: dict) -> tuple[dict[str, dict[str, str]], dict[str, dict[str, list]]]:
    caps = {"C-s6": 6, "C-s12": 12, "C-sall": None}
    texts: dict[str, dict[str, str]] = {"P": {}, "R": {}, "C": {}, "C-full": {}, "C+L": {},
                                        **{k: {} for k in caps}}
    sections: dict[str, dict[str, list]] = {"C": {}, "C-full": {}, "C+L": {}, **{k: {} for k in caps}}
    for cv_id, cv in labels["cvs"].items():
        pdf = (REPO / "infra" / "minio" / "cvs" / cv["file"]).read_bytes()
        texts["P"][cv_id] = profile[cv_id]
        texts["R"][cv_id] = raw_text(pdf)
        full = parsed(pdf, cv["name"])
        texts["C"][cv_id] = SEPARATOR.join(s["text"] for s in full)
        sections["C"][cv_id] = [(s["key"], s["text"]) for s in full]
        every = parsed(pdf, cv["name"], include_all=True)
        texts["C-full"][cv_id] = SEPARATOR.join(s["text"] for s in every)
        sections["C-full"][cv_id] = [(s["key"], s["text"]) for s in every]
        labelled = [(s["key"], f"{PREFIXES[s['key']]}: {s['text']}") for s in full]
        texts["C+L"][cv_id] = SEPARATOR.join(t for _, t in labelled)
        sections["C+L"][cv_id] = labelled
        for variant, cap in caps.items():
            capped = parsed(pdf, cv["name"], cap)
            texts[variant][cv_id] = SEPARATOR.join(s["text"] for s in capped)
            sections[variant][cv_id] = [(s["key"], s["text"]) for s in capped]
    return texts, sections


def level_of(score: float) -> int:
    return sum(1 for t in THRESHOLDS if score >= t)


def ndcg(ranked_grades: list[int], all_grades: list[int], k: int) -> float:
    def dcg(gs):
        return sum((2 ** g - 1) / math.log2(i + 2) for i, g in enumerate(gs[:k]))
    ideal = dcg(sorted(all_grades, reverse=True))
    return dcg(ranked_grades) / ideal if ideal else float("nan")


def ranks(values: list[float]) -> list[float]:
    order = sorted(range(len(values)), key=lambda i: values[i])
    out = [0.0] * len(values)
    i = 0
    while i < len(order):
        j = i
        while j + 1 < len(order) and values[order[j + 1]] == values[order[i]]:
            j += 1
        for k in range(i, j + 1):
            out[order[k]] = (i + j) / 2 + 1
        i = j + 1
    return out


def spearman(xs: list[float], ys: list[float]) -> float:
    rx, ry = ranks(xs), ranks(ys)
    mx, my = sum(rx) / len(rx), sum(ry) / len(ry)
    cov = sum((a - mx) * (b - my) for a, b in zip(rx, ry))
    vx = math.sqrt(sum((a - mx) ** 2 for a in rx))
    vy = math.sqrt(sum((b - my) ** 2 for b in ry))
    return cov / (vx * vy) if vx and vy else float("nan")


def mean(values):
    values = [v for v in values if not math.isnan(v)]
    return sum(values) / len(values) if values else float("nan")


def coverage(model, sections: dict[str, list]) -> float:
    """Share of CVs whose headline, skills and job titles all fit in the 126-token window."""
    limit = model.max_seq_length - 2
    ok = 0
    for parts in sections.values():
        used, fits = 0, True
        for index, (key, text) in enumerate(parts):
            used += len(model.tokenizer.encode((SEPARATOR if index else "") + text, add_special_tokens=False))
            if key in KEY_SECTIONS and used > limit:
                fits = False
        ok += fits
    return ok / len(sections)


def evaluate(scores: dict[tuple[str, int], float], grade: dict, labels: dict, job_ids: list[int]) -> dict:
    nd, p5, rr, leak, shown_n = [], [], [], [], []
    for cv_id in labels["cvs"]:
        ranked = sorted(job_ids, key=lambda j: -scores[(cv_id, j)])
        gs = [grade[(cv_id, j)] for j in ranked]
        nd.append(ndcg(gs, gs, 10))
        p5.append(sum(g >= 2 for g in gs[:5]) / 5)
        first = next((i for i, g in enumerate(gs) if g >= 2), None)
        rr.append(1 / (first + 1) if first is not None else 0.0)
        shown = [j for j in ranked if level_of(scores[(cv_id, j)]) >= 1]
        shown_n.append(len(shown))
        leak.append(sum(grade[(cv_id, j)] == 0 for j in shown) / len(shown) if shown else 0.0)
    rho = []
    for job_id in job_ids:
        cvs = list(labels["cvs"])
        gs = [grade[(c, job_id)] for c in cvs]
        if len(set(gs)) > 1:
            rho.append(spearman([scores[(c, job_id)] for c in cvs], gs))

    failures = []
    for cv_id, expected in EXPECTED_TOP.items():
        shown = visible(scores, labels, cv_id, job_ids)
        if not shown or shown[0] != expected:
            failures.append(f"top({labels['cvs'][cv_id]['name']})={shown[:1]} expected {expected}")
    for cv_id, expected in ONLY_SHOWN.items():
        shown = visible(scores, labels, cv_id, job_ids)
        if shown != expected:
            failures.append(f"shown({labels['cvs'][cv_id]['name']})={shown} expected {expected}")
    for job_id, cv_ids in NOT_RELEVANT_ON.items():
        for cv_id in cv_ids:
            if level_of(scores[(cv_id, job_id)]) != 0:
                failures.append(f"{labels['cvs'][cv_id]['name']} on {job_id} is level "
                                f"{level_of(scores[(cv_id, job_id)])}, expected 0")
    if EXPIRED_JOB in job_ids:
        failures.append(f"expired job {EXPIRED_JOB} is in the job set")
    return {"ndcg10": mean(nd), "p5": mean(p5), "mrr": mean(rr), "leak": mean(leak),
            "shown": mean(shown_n), "spearman": mean(rho), "failures": failures}


def visible(scores, labels, cv_id, job_ids) -> list[int]:
    applied = set(labels["cvs"][cv_id]["applied"])
    ranked = sorted((j for j in job_ids if j not in applied), key=lambda j: -scores[(cv_id, j)])
    return [j for j in ranked if level_of(scores[(cv_id, j)]) >= 1]


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default=os.environ.get("MODEL_PATH", str(REPO / "E9_biencoder_combined")))
    parser.add_argument("--detail", help="print per-CV visible recommendations for this variant")
    parser.add_argument("--json", help="write the metrics to this file")
    args = parser.parse_args()

    from sentence_transformers import SentenceTransformer

    jobs = load("seed_jobs.json")
    labels = load("seed_labels.json")
    profile = load("seed_profile_texts.json")
    job_ids = [job["id"] for job in jobs]
    _JOB_LEVELS.update({job["id"]: job["level"] for job in jobs})
    grade = grades(labels, job_ids)

    model = SentenceTransformer(args.model)
    norm = lambda t: " ".join(t.split())  # noqa: E731  same as app._normalize
    job_vectors = model.encode([norm(job["text"]) for job in jobs], normalize_embeddings=True)
    texts, sections = build_variants(labels, profile)

    results = {}
    all_scores = {}
    for variant, by_cv in texts.items():
        cv_ids = list(by_cv)
        vectors = model.encode([norm(by_cv[c]) for c in cv_ids], normalize_embeddings=True)
        sims = vectors @ job_vectors.T
        scores = {(c, j): float(sims[i, k]) for i, c in enumerate(cv_ids) for k, j in enumerate(job_ids)}
        all_scores[variant] = scores
        results[variant] = evaluate(scores, grade, labels, job_ids)
        results[variant]["coverage"] = coverage(model, sections[variant]) if variant in sections else None

    print(f"{len(labels['cvs'])} CVs x {len(job_ids)} jobs, labels: {labels['_status'][:5]}\n")
    print("| Variant | NDCG@10 | P@5 | MRR | Leak | Shown | Spearman | Key-in-window | Assertions |")
    print("|---|---|---|---|---|---|---|---|---|")
    for variant, r in results.items():
        cov = f"{r['coverage']:.0%}" if r["coverage"] is not None else "-"
        status = "pass" if not r["failures"] else f"{len(r['failures'])} fail"
        print(f"| {variant} | {r['ndcg10']:.3f} | {r['p5']:.3f} | {r['mrr']:.3f} | {r['leak']:.1%} | "
              f"{r['shown']:.1f} | {r['spearman']:.3f} | {cov} | {status} |")
    for variant, r in results.items():
        for failure in r["failures"]:
            print(f"  {variant}: {failure}")

    if args.detail:
        scores = all_scores[args.detail]
        titles = {job["id"]: job["title"] for job in jobs}
        print(f"\nVisible recommendations, variant {args.detail}:")
        for cv_id, cv in labels["cvs"].items():
            shown = visible(scores, labels, cv_id, job_ids)[:4]
            items = ", ".join(f"{titles[j]} [{grade[(cv_id, j)]}] {scores[(cv_id, j)]:.3f}" for j in shown)
            print(f"  {cv_id} {cv['name']:<10} {items}")

    if args.json:
        Path(args.json).write_text(json.dumps(results, indent=1), encoding="utf-8")


if __name__ == "__main__":
    main()
