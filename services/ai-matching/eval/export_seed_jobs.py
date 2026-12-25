"""Rebuild the job matching texts from infra/postgres/seed-full.sql, without a running database.

seed_jobs.json was exported before the seed jobs were rewritten in Vietnamese. This writes
seed_jobs_current.json with the same job ids and the text job-service builds today, following
JobMatchingText.java: title, skills, requirements, description.

Usage (from services/ai-matching):  python eval/export_seed_jobs.py
"""
from __future__ import annotations

import json
import re
from pathlib import Path

HERE = Path(__file__).resolve().parent
SEED_SQL = HERE.parent.parent.parent / "infra" / "postgres" / "seed-full.sql"

STRING = r"'((?:[^']|'')*)'"
JOB = re.compile(
    r"\((\d+), \d+, \d+, '[^']*', " + STRING + r",\s*" + STRING + r",\s*" + STRING + r",\s*(?:NULL|" + STRING + r"),\s*"
    + STRING + r", (?:\d+|NULL), (?:\d+|NULL), '\w+', '(\w+)', '\w+', \d+, '(\w+)',")
SKILLS = re.compile(r"\((\d+), '([^']*)'\)")


def clean(value: str) -> str:
    """Same as JobMatchingText.add: drop tags, collapse whitespace, drop trailing punctuation."""
    value = re.sub(r"<[^>]+>", " ", value.replace("''", "'"))
    return re.sub(r"[\s.;,:]+$", "", re.sub(r"\s+", " ", value).strip())


def main() -> None:
    sql = SEED_SQL.read_text(encoding="utf-8")
    skills_block = sql.split("INSERT INTO job_db.job_skills", 1)[1].split(") AS s(job_id, skills)", 1)[0]
    skills = {int(i): [s.strip() for s in names.split(",")] for i, names in SKILLS.findall(skills_block)}
    jobs_block = sql.split("CREATE TEMP TABLE seed_job ", 1)[1].split(") AS j(id, t,", 1)[0]
    parsed = {int(m[1]): m for m in JOB.finditer(jobs_block)}

    out = []
    for old in json.loads((HERE / "seed_jobs.json").read_text(encoding="utf-8")):
        match = parsed.get(old["id"])
        if match is None:
            if old["id"] > 1000:
                raise SystemExit(f"job {old['id']} not found in {SEED_SQL.name}")
            out.append(old)     # jobs 1-3 come from job-service's own migration and have not changed
            continue
        if match[8] != "PUBLISHED":
            raise SystemExit(f"job {old['id']} is {match[8]}, expected PUBLISHED")
        title, description, requirements = match[2], match[3], match[4]
        parts = [clean(title), ", ".join(skills[old["id"]]), clean(requirements), clean(description)]
        out.append({"id": old["id"], "title": clean(title), "level": match[7], "skills": skills[old["id"]],
                    "text": ". ".join(p for p in parts if p)})
    path = HERE / "seed_jobs_current.json"
    path.write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"wrote {len(out)} jobs to {path.name}")


if __name__ == "__main__":
    main()
