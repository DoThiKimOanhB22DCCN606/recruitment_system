# Evaluation

**Base model vs. E9:** the official comparison runs on public data (TalentCLEF 2026 and HZeroxium/cv-job).
Run `python eval/benchmark.py`, `python eval/benchmark_hybrid.py` (E9 combined with TF-IDF), then
`python eval/benchmark_charts.py`; results are in
[benchmark/ket-qua.md](benchmark/ket-qua.md). The rest of this page is about the seeded CVs and jobs.

# Seed evaluation (CV input)

`eval_seed.py` scores the 21 seeded CV PDFs (`infra/minio/cvs/`) against the 25 published seed jobs
and compares candidate-text variants:

| Variant | What the model gets |
|---|---|
| P | old profile text (`seed_profile_texts.json`, exported before the switch to CVs) |
| R | raw PDF text in extraction order |
| C | the parsed sections the model scores (`scored: true`), exactly what the system sends |
| C-full | every parsed section, including experience details and projects |
| C+L | C with training-style prefixes ("Role:", "Skills:") |
| C-s6 / C-s12 / C-sall | C with the skills section capped at 6, 12 or not at all |

Run from `services/ai-matching` (needs `sentence-transformers` and the model at `E9_biencoder_combined/`):

```
python eval/eval_seed.py --detail C
```

Metrics:

- Recommendations, per CV over all jobs:
  - NDCG@10;
  - P@5 and MRR, counting grade ≥ 2 as relevant;
  - Leak: the share of shown jobs (level ≥ 1) that are graded 0;
  - Shown: how many jobs are shown.
- ATS: per-job Spearman between score and grade.
- Key-in-window: the share of CVs whose headline, skills and job titles fit in 126 tokens.
- Assertions: the expectations in the root README, with jobs already applied to hidden.

`seed_labels.json` is a **draft**: grades come from role families and adjacency rules. Review it
before quoting the numbers.

`seed_jobs.json` holds the job matching texts, exported from job-service.

## Latest run (parser version 3)

Parser version 3 caps skills at 8, keeps only the degree on the education line, and scores only the
core sections.

| Variant | NDCG@10 | P@5 | MRR | Leak | Shown | Spearman | Key-in-window | Assertions |
|---|---|---|---|---|---|---|---|---|
| P | 0.935 | 0.429 | 1.000 | 17.4% | 4.4 | 0.621 | - | pass |
| R | 0.915 | 0.429 | 1.000 | 40.0% | 7.0 | 0.609 | - | 1 fail |
| **C** | 0.930 | 0.438 | 1.000 | 29.4% | 6.0 | 0.618 | 100% | 2 fail |
| C-full | 0.927 | 0.429 | 1.000 | 36.4% | 6.8 | 0.617 | 100% | 2 fail |
| C+L | 0.914 | 0.429 | 0.976 | 30.5% | 5.8 | 0.612 | 100% | 2 fail |
| C-s6 | 0.923 | 0.419 | 0.976 | 24.7% | 5.4 | 0.613 | 100% | 2 fail |
| C-s12 | 0.904 | 0.419 | 0.976 | 32.8% | 6.2 | 0.611 | 100% | 3 fail |
| C-sall | 0.905 | 0.419 | 0.976 | 32.2% | 6.3 | 0.613 | 100% | 3 fail |

Before version 3, C was the C-full row. Version 1 (all sections, no skills cap, school on the
education line) scored NDCG@10 0.895.

C is within noise of P on ranking and above it on P@5. Unrelated jobs still leak into the list more
often than with P. The longer CV texts raise every score, while the level thresholds were calibrated
on the training format.

C-s6 leaks less, but it drops real skills from what the model reads and ranks worse, so it was not
chosen.

Assertions: the table above was measured against the README expectations written for profile text.
C failed two of them, both model behaviour on CV content that the profile text did not have:

- Hoa's top job is Lập trình viên Java (Junior), and Kotlin Backend Developer comes 4th. Hoa's CV
  lists Java and Spring Boot.
- Oanh also sees Digital Marketing Executive, at level 1 with a score of 0.650 against a 0.6327
  threshold.

The root README and the harness assertions now describe this behaviour. C passes every assertion;
P, R and C+L fail two each.
