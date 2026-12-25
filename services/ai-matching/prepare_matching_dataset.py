"""Prepare reproducible CV–JD datasets from the project's raw data.

Structured benchmark positives and rule-derived pairs are kept identifiable.
The binary applicant dataset is exported separately with its original labels.
"""

import argparse
import csv
import hashlib
import html
import json
import random
import re
import unicodedata
from collections import Counter, defaultdict
from pathlib import Path

import pyarrow.parquet as pq


SEED = 42
FIELDS = ["cv_id", "jd_id", "cv_text", "jd_text", "label", "source", "label_method", "language"]

# Independent domain vocabulary for selecting Vietnamese postings and generating
# synthetic candidate profiles. Technical skill names retain their original spelling.
VI_ROLES = {
    "Lập trình viên Java": (r"\bjava\b", ["Java", "Spring Boot", "Spring", "SQL", "MySQL", "REST", "Git", "Docker", "Hibernate", "Maven"]),
    "Lập trình viên Frontend": (r"frontend|front.end|\breact\b|\bvue\b|angular", ["JavaScript", "TypeScript", "React", "Vue", "Angular", "HTML", "CSS", "Git", "Redux", "REST"]),
    "Lập trình viên Python": (r"\bpython\b", ["Python", "Django", "Flask", "FastAPI", "SQL", "PostgreSQL", "Git", "Docker", "Pandas", "REST"]),
    "Kiểm thử phần mềm": (r"tester|kiểm thử|\bqa\b|\bqc\b", ["SQL", "Selenium", "Postman", "Jira", "API", "Automation", "Java", "Python", "Test Case", "Git"]),
    "Nhân viên kế toán": (r"kế toán|accountant|kiểm toán", ["Excel", "MISA", "SAP", "FAST", "kế toán", "báo cáo tài chính", "thuế", "hóa đơn", "đối chiếu", "kiểm toán"]),
    "Nhân viên marketing": (r"marketing|seo|quảng cáo", ["SEO", "Google Ads", "Facebook Ads", "Content", "Marketing", "Google Analytics", "Canva", "Photoshop", "Excel", "Social Media"]),
}


def clean(value):
    return " ".join(unicodedata.normalize("NFC", str(value or "")).split())


def joined(values):
    return ", ".join(clean(v) for v in (values or []) if clean(v))


def cv_text(row):
    return clean(f"Role: {row['role']}. Seniority: {row['seniority']}. "
                 f"Experience: {row['years_experience']} years. Industry: {row['industry']}. "
                 f"Education: {row['education']}. Skills: {joined(row['skills'])}. "
                 f"Summary: {row['summary']}. Experience details: {joined(row['experience_bullets'])}.")


def jd_text(row):
    return clean(f"Title: {row['job_title']}. Seniority: {row['seniority']}. Industry: {row['industry']}. "
                 f"Required skills: {joined(row['must_have_skills'])}. "
                 f"Preferred skills: {joined(row['nice_to_have_skills'])}. "
                 f"Description: {row['description']}. Responsibilities: {joined(row['responsibilities'])}. "
                 f"Requirements: {joined(row['requirements'])}.")


def split_documents(rows, text_key, rng):
    groups = defaultdict(list)
    for row in rows:
        groups[row[text_key].casefold()].append(row)
    keys = sorted(groups)
    rng.shuffle(keys)
    first, second = int(len(keys) * .7), int(len(keys) * .85)
    return {name: [row for key in part for row in groups[key]]
            for name, part in zip(("train", "dev", "test"), (keys[:first], keys[first:second], keys[second:]))}


def select_pairs(jobs, resumes, matches, rng, per_label):
    resume_index = {r["resume_id"]: r for r in resumes}
    for job in jobs:
        positive = set(matches[job["job_id"]])
        required = {clean(skill).casefold() for skill in job["must_have_skills"]}
        buckets = {label: [] for label in range(4)}
        for cv in resumes:
            cv_id = cv["resume_id"]
            if cv_id in positive:
                buckets[3].append(cv_id)
                continue
            skills = cv["skill_set"]
            coverage = len(required & skills) / len(required) if required else 0
            same_role = cv["role"].casefold() == job["job_title"].casefold()
            if same_role and coverage >= .5:
                buckets[2].append(cv_id)
            elif same_role or coverage >= .34:
                buckets[1].append(cv_id)
            elif not same_role and coverage == 0:
                buckets[0].append(cv_id)

        methods = {0: "weak_different_role_no_required_skills", 1: "weak_partial_role_or_skill_match",
                   2: "weak_same_role_required_skill_coverage", 3: "benchmark_relevant_resume_ids"}
        for label, ids in buckets.items():
            # Sampling only within the split, retaining all available if fewer than quota.
            for cv_id in rng.sample(ids, min(per_label, len(ids))):
                cv = resume_index[cv_id]
                yield {"cv_id": cv_id, "jd_id": job["job_id"], "cv_text": cv["text"],
                       "jd_text": job["text"], "label": label, "source": "structured_benchmark",
                       "label_method": methods[label], "language": "en"}


def write_csv(path, rows):
    with path.open("w", encoding="utf-8-sig", newline="") as stream:
        writer = csv.DictWriter(stream, fieldnames=FIELDS)
        writer.writeheader()
        writer.writerows(rows)


def fingerprint(text):
    return hashlib.sha256(text.casefold().encode("utf-8")).hexdigest()[:24]


def strip_markup(value):
    return clean(re.sub(r"<[^>]*>", " ", html.unescape(str(value or ""))))


def listed_skills(text, vocabulary):
    return {skill for skill in vocabulary
            if re.search(r"(?<!\w)" + re.escape(skill) + r"(?!\w)", text, re.IGNORECASE)}


def vietnamese_jobs(raw, rng, limit):
    source = pq.ParquetFile(raw / "vietnamese-job-descriptions" / "data.parquet")
    # Reservoir sample within each role to avoid taking only the first year's postings.
    buckets = {role: [] for role in VI_ROLES}
    seen_counts = Counter()
    seen_texts = set()
    columns = ["id", "job_title", "job_description", "requirements", "experience_level", "education_level"]
    for batch in source.iter_batches(batch_size=4096, columns=columns):
        for row in batch.to_pylist():
            title = strip_markup(row["job_title"])
            role = next((r for r, (pattern, _) in VI_ROLES.items() if re.search(pattern, title, re.I)), None)
            if role is None:
                continue
            description = strip_markup(row["job_description"])
            requirements = strip_markup(row["requirements"])
            if len(description + requirements) < 100:
                continue
            skills = listed_skills(title + " " + requirements, VI_ROLES[role][1])
            if len(skills) < 3:
                continue
            text = clean(f"Vị trí: {title}. Yêu cầu: {requirements}. Mô tả: {description}. "
                         f"Kinh nghiệm: {strip_markup(row['experience_level'])}. Học vấn: {strip_markup(row['education_level'])}.")
            key = fingerprint(text)
            if key in seen_texts:
                continue
            seen_texts.add(key)
            seen_counts[role] += 1
            item = {"jd_id": f"VI_J_{row['id']}", "role": role, "text": text, "required": skills}
            bucket = buckets[role]
            if len(bucket) < limit:
                bucket.append(item)
            else:
                index = rng.randrange(seen_counts[role])
                if index < limit:
                    bucket[index] = item
    return [job for bucket in buckets.values() for job in bucket]


def vietnamese_pairs(jobs, rng, split, seen_cv):
    # These are synthetic profiles derived from domain skill lists, never real CVs.
    # Generate one independent profile per label per JD, with explicit provenance.
    for job in jobs:
        role, required = job["role"], sorted(job["required"])
        vocabulary = VI_ROLES[role][1]
        other_roles = [r for r in VI_ROLES if r != role and
                       set(VI_ROLES[r][1]).difference(required)]
        for label in range(4):
            for _ in range(150):
                candidate_role = rng.choice(other_roles) if label == 0 else role
                pool = sorted(set(VI_ROLES[candidate_role][1]) - set(required))
                if label == 0:
                    chosen = rng.sample(pool, min(len(pool), rng.randint(2, 5)))
                else:
                    count = {1: max(1, (len(required) - 1) // 3),
                             2: (len(required) + 1) // 2,
                             3: len(required)}[label]
                    chosen = rng.sample(required, count)
                    chosen.extend(rng.sample(pool, min(len(pool), rng.randrange(4))))
                rng.shuffle(chosen)
                years = rng.randint(0, 12)
                education = rng.choice(["Cao đẳng", "Đại học", "Thạc sĩ", "Chứng chỉ nghề"])
                # Profile wording is independent of the original JD text.
                task = rng.choice(["Tham gia dự án và phối hợp với đồng nghiệp",
                                   "Thực hiện nhiệm vụ chuyên môn và báo cáo kết quả",
                                   "Hỗ trợ triển khai công việc và cải thiện quy trình",
                                   "Phụ trách các đầu việc chuyên môn và xử lý vấn đề"])
                cv = clean(f"Vị trí chuyên môn: {candidate_role}. Kinh nghiệm: {years} năm. "
                           f"Học vấn: {education}. Kỹ năng: {', '.join(chosen)}. {task}.")
                key = fingerprint(f"{candidate_role}|{years}|{education}|{','.join(sorted(chosen))}")
                if key in seen_cv:
                    continue
                seen_cv.add(key)
                yield {"cv_id": f"VI_R_{key}", "jd_id": job["jd_id"], "cv_text": cv,
                       "jd_text": job["text"], "label": label, "source": "vietnamese_jd_synthetic_cv",
                       "label_method": "synthetic_role_skill_coverage", "language": "vi"}
                break


def binary_applicants(raw, output):
    # Preserve the source labels and exclude separate demographic/identity columns.
    source = raw / "dataset (1)" / "job_applicant_dataset.csv"
    pairs = []
    with source.open(encoding="utf-8-sig", newline="") as stream:
        for row in csv.DictReader(stream):
            cv, jd = clean(row["Resume"]), clean(row["Job Description"])
            name = clean(row["Job Applicant Name"])
            if name:
                cv = clean(re.sub(re.escape(name), "[NAME]", cv, flags=re.IGNORECASE))
            if cv and jd and row["Best Match"] in ("0", "1"):
                pairs.append({"cv_id": fingerprint(cv), "jd_id": fingerprint(jd), "cv_text": cv,
                              "jd_text": jd, "label": int(row["Best Match"]), "source": "job_applicant_dataset",
                              "label_method": "original_binary_best_match", "language": "en"})
    write_csv(output / "applicant_binary.csv", pairs)
    return dict(Counter(p["label"] for p in pairs))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--raw", type=Path, default=Path("raw dataset"))
    parser.add_argument("--output", type=Path, default=Path("processed dataset"))
    parser.add_argument("--per-label", type=int, default=4)
    parser.add_argument("--vi-jobs-per-role", type=int, default=150)
    args = parser.parse_args()
    if args.per_label < 1 or args.vi_jobs_per_role < 1:
        parser.error("sampling limits must be positive")
    args.output.mkdir(parents=True, exist_ok=True)
    base = args.raw / "dataset" / "dataset"
    tables = {name: pq.read_table(base / name / "train-00000-of-00001.parquet").to_pylist()
              for name in ("jobs", "resumes", "matches")}
    for cv in tables["resumes"]:
        cv["text"] = cv_text(cv)
        cv["skill_set"] = {clean(skill).casefold() for skill in cv["skills"]}
    for job in tables["jobs"]:
        job["text"] = jd_text(job)
    matches = {row["job_id"]: row["relevant_resume_ids"] for row in tables["matches"]}
    rng = random.Random(SEED)
    jobs = split_documents(tables["jobs"], "text", rng)
    cvs = split_documents(tables["resumes"], "text", rng)
    vi_rng = random.Random(SEED + 1)
    vi_jobs = split_documents(vietnamese_jobs(args.raw, vi_rng, args.vi_jobs_per_role), "text", vi_rng)
    seen_vi_cv = set()
    summary = {"seed": SEED, "split_unit": "unique normalized CV and JD texts independently",
               "split_ratios": [0.7, 0.15, 0.15], "pairs_per_label_per_job_max": args.per_label,
               "labels": {"0": "weak: different role, no required skill overlap",
                          "1": "weak: same role or at least 34% required skill coverage",
                          "2": "weak: same role and at least 50% required skill coverage",
                          "3": "source benchmark relevant resume"}, "splits": {}}
    for split in ("train", "dev", "test"):
        pairs = list(select_pairs(jobs[split], cvs[split], matches, rng, args.per_label))
        pairs.extend(vietnamese_pairs(vi_jobs[split], vi_rng, split, seen_vi_cv))
        rng.shuffle(pairs)
        write_csv(args.output / f"{split}.csv", pairs)
        summary["splits"][split] = {"pairs": len(pairs), "labels": dict(Counter(p["label"] for p in pairs)),
                                      "languages": dict(Counter(p["language"] for p in pairs)),
                                      "labels_by_language": {lang: dict(Counter(p["label"] for p in pairs if p["language"] == lang))
                                                             for lang in ("en", "vi")},
                                      "jobs": len({p["jd_id"] for p in pairs}),
                                      "resumes": len({p["cv_id"] for p in pairs})}
    summary["applicant_binary_labels"] = binary_applicants(args.raw, args.output)
    summary["vietnamese_label_rules"] = {"0": "different role, no extracted required skills",
                                         "1": "same role, roughly one third or fewer required skills",
                                         "2": "same role, roughly half required skills (rounded up)",
                                         "3": "same role, all extracted required skills"}
    summary["notes"] = ["New bilingual benchmark, not the historic E9 split.",
                        "Labels 0–2 are weak labels inferred from role/skills, not human judgments.",
                        "Vietnamese JD text is from the raw source; CVs and all four labels are synthetic and rule-derived. Scores do not establish real-world Vietnamese matching performance.",
                        "Binary applicant labels are kept separate, with demographic fields excluded."]
    (args.output / "dataset_summary.json").write_text(json.dumps(summary, indent=2), encoding="utf-8")
    print(json.dumps(summary, indent=2))


if __name__ == "__main__":
    main()
