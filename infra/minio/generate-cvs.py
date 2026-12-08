"""Generate one CV PDF per seeded CV row, in the layout of the sample developer CV.

Profile facts (name, contact, titles, companies, dates, skills, schools, languages, certificates,
links) are read from the running database, so every PDF matches what seed-full.sql wrote. The
extra detail a real CV carries (objective, achievement bullets, projects, GPA, skill groups) comes
from cv-content.json next to this script. The script refuses to render if that content no longer
fits the profile (unknown company or school, a profile skill missing from the skill groups).

Run from anywhere, with the Docker stack up and the database seeded:
    python infra/minio/generate-cvs.py
Output: infra/minio/cvs/<candidate_id>/<file_name>, the same path as the MinIO object key.
Needs Microsoft Edge or Google Chrome (headless printing). Python standard library only.
"""
from __future__ import annotations

import html
import json
import shutil
import subprocess
import sys
import tempfile
from datetime import date
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
OUT_DIR = HERE / "cvs"
CONTENT_FILE = HERE / "cv-content.json"

# Seeded CV rows only: a CV a tester uploads by hand is not part of the demo world.
SEEDED_CV_IDS = [*range(91001, 91005), *range(91011, 91026), 92024, 93024]

BROWSERS = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Google\Chrome\Application\chrome.exe",
    r"C:\Program Files (x86)\Google\Chrome\Application\chrome.exe",
    "msedge", "google-chrome", "chromium", "chrome",
]

QUERY = """
SELECT json_build_object(
  'cvId', cv.id, 'candidateId', c.id, 'fileName', cv.file_name,
  'name', c.full_name, 'email', c.email, 'phone', c.phone, 'city', c.address,
  'headline', c.headline, 'summary', c.summary, 'openToWork', c.open_to_work,
  'experiences', COALESCE((SELECT json_agg(json_build_object('company', e.company_name, 'title', e.job_title,
      'start', e.start_date, 'end', e.end_date, 'current', e.is_current, 'description', e.description)
      ORDER BY e.start_date DESC) FROM candidate_db.candidate_experiences e WHERE e.candidate_id = c.id), '[]'),
  'educations', COALESCE((SELECT json_agg(json_build_object('school', d.school_name, 'degree', d.degree,
      'field', d.field_of_study, 'start', d.start_date, 'end', d.end_date, 'description', d.description)
      ORDER BY d.start_date DESC) FROM candidate_db.candidate_educations d WHERE d.candidate_id = c.id), '[]'),
  'skills', COALESCE((SELECT json_agg(s.skill_name ORDER BY s.id) FROM candidate_db.candidate_skills s
      WHERE s.candidate_id = c.id), '[]'),
  'languages', COALESCE((SELECT json_agg(json_build_object('language', l.language, 'level', l.proficiency)
      ORDER BY l.id) FROM candidate_db.candidate_languages l WHERE l.candidate_id = c.id), '[]'),
  'certificates', COALESCE((SELECT json_agg(json_build_object('name', x.name, 'issuer', x.issued_by,
      'issued', x.issued_date) ORDER BY x.issued_date) FROM candidate_db.candidate_certificates x
      WHERE x.candidate_id = c.id), '[]'),
  'links', COALESCE((SELECT json_agg(json_build_object('title', p.title, 'url', p.url) ORDER BY p.id)
      FROM candidate_db.candidate_portfolio_links p WHERE p.candidate_id = c.id), '[]'))
FROM candidate_db.candidate_cvs cv JOIN candidate_db.candidates c ON c.id = cv.candidate_id
WHERE cv.id IN ({ids}) ORDER BY cv.id;
"""

LANGUAGE_LEVELS = {
    "NATIVE": "Native", "BEGINNER": "Beginner", "ELEMENTARY": "Elementary", "INTERMEDIATE": "Intermediate",
    "UPPER_INTERMEDIATE": "Upper-intermediate", "ADVANCED": "Advanced", "FLUENT": "Fluent", "PROFICIENT": "Proficient",
}
MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]


def fail(message: str) -> None:
    sys.exit(f"generate-cvs: {message}")


def load_profiles() -> list[dict]:
    sql = QUERY.format(ids=", ".join(map(str, SEEDED_CV_IDS)))
    result = subprocess.run(
        ["docker", "compose", "exec", "-T", "rms-postgres", "psql", "-U", "rms_user", "-d", "rms", "-At"],
        input=sql.encode("utf-8"), capture_output=True, cwd=ROOT)
    if result.returncode != 0:
        fail("could not read the profiles from the database:\n" + result.stderr.decode("utf-8", "replace"))
    rows = [json.loads(line) for line in result.stdout.decode("utf-8").splitlines() if line.strip()]
    missing = sorted(set(SEEDED_CV_IDS) - {r["cvId"] for r in rows})
    if missing:
        fail(f"CV rows {missing} are not in the database; run infra/postgres/seed-full.ps1 first.")
    return rows


def norm(text: str) -> str:
    return "".join(ch for ch in text.lower() if ch.isalnum())


def validate(profile: dict, content: dict) -> list[str]:
    """The enriched content must extend the profile, never contradict it."""
    errors = []
    companies = {e["company"] for e in profile["experiences"]}
    for company in content.get("experience", {}):
        if company not in companies:
            errors.append(f"experience entry '{company}' is not a company in the profile")
    for company in companies - set(content.get("experience", {})):
        errors.append(f"profile company '{company}' has no achievement bullets")
    for extra in content.get("extraExperience", []):
        if extra["company"] in companies:
            errors.append(f"extraExperience '{extra['company']}' duplicates a profile job")
    schools = {d["school"] for d in profile["educations"]}
    for school in content.get("education", {}):
        if school not in schools:
            errors.append(f"education entry '{school}' is not a school in the profile")
    if schools and content.get("extraEducation"):
        errors.append("extraEducation is only for profiles without education")
    grouped = {norm(skill) for _, skills in content.get("skillGroups", []) for skill in skills}
    for skill in profile["skills"]:
        if norm(skill) not in grouped:
            errors.append(f"profile skill '{skill}' is missing from skillGroups")
    for key in ("objective", "skillGroups"):
        if not content.get(key):
            errors.append(f"'{key}' is required")
    return errors


def month_year(value: str | None) -> str:
    if not value:
        return "Present"
    d = date.fromisoformat(value[:10]) if len(value) > 7 else date.fromisoformat(value + "-01")
    return f"{d.month:02d}/{d.year}"


def mon_year(value: str | None) -> str:
    if not value:
        return "Present"
    d = date.fromisoformat(value[:10]) if len(value) > 7 else date.fromisoformat(value + "-01")
    return f"{MONTHS[d.month - 1]} {d.year}"


def initials(name: str) -> str:
    return "".join(part[0] for part in name.split()[:2]).upper()


def e(text) -> str:
    return html.escape(str(text))


def link(url: str) -> str:
    return f'<a href="{e(url)}">{e(url)}</a>'


def section(title: str, body: str) -> str:
    return f'<section><h2><span class="tri">&#9660;</span> {e(title)}</h2>{body}</section>'


def bullets(items: list[str], cls: str = "") -> str:
    if not items:
        return ""
    return f'<ul class="{cls}">' + "".join(f"<li>{item}</li>" for item in items) + "</ul>"


def entry(heading: str, facts: list[str], role: str, achievements: list[str]) -> str:
    """One block in the sample's project style: '- Heading', then • facts, • role with ○ bullets."""
    items = list(facts)
    if role:
        items.append(e(role) + bullets([e(a) for a in achievements], "sub"))
    return f'<div class="entry"><p class="entry-head">- {heading}</p>{bullets(items)}</div>'


def render(profile: dict, content: dict) -> str:
    title = content.get("title") or profile["headline"]
    city = profile["city"]
    availability = content.get("availability") or f"Full-time | Onsite in {city}"
    if profile["openToWork"]:
        availability += " | Open to work"
    contact = " &ndash; ".join(f'<span class="nw">{e(x)}</span>' for x in (title, city, profile["email"], profile["phone"]) if x)

    sections: dict[str, str] = {}
    sections["objective"] = section("Objective", f"<p>{e(content['objective'])}</p>")

    jobs = []
    for job in profile["experiences"]:
        extra = content["experience"][job["company"]]
        facts = []
        if extra.get("tech"):
            facts.append(e(content.get("techLabel", "Technologies")) + ": " + e(", ".join(extra["tech"])) + ".")
        if extra.get("team"):
            facts.append("Team: " + e(extra["team"]))
        period = f"{month_year(job['start'])} &ndash; {month_year(None if job['current'] else job['end'])}"
        jobs.append(entry(e(job["company"]), facts, f"{job['title']} ({period})".replace("&ndash;", "–"),
                          [job["description"], *extra.get("bullets", [])] if job.get("description") else extra.get("bullets", [])))
    for job in content.get("extraExperience", []):
        facts = ["Technologies: " + e(", ".join(job["tech"])) + "."] if job.get("tech") else []
        period = f"{month_year(job['start'])} – {month_year(job.get('end'))}"
        jobs.append(entry(e(job["company"]), facts, f"{job['title']} ({period})", job.get("bullets", [])))
    if jobs:
        sections["experience"] = section("Experience", "".join(jobs))

    projects = []
    for project in content.get("projects", []):
        head = e(project["name"])
        if project.get("link"):
            head += " | Link: " + link(project["link"])
        facts = []
        if project.get("team"):
            facts.append("Team size: " + e(project["team"]))
        if project.get("tech"):
            facts.append(e(content.get("techLabel", "Technologies")) + ": " + e(", ".join(project["tech"])) + ".")
        role = f"{project['role']} ({project['period']})" if project.get("period") else project.get("role", "")
        projects.append(entry(head, facts, role, project.get("bullets", [])))
    if projects:
        sections["projects"] = section("Projects", "".join(projects))

    schools = []
    for edu in profile["educations"]:
        extra = content.get("education", {}).get(edu["school"], {})
        schools.append(education_block(edu["school"], edu["degree"], edu["field"], edu["start"], edu["end"],
                                       extra.get("gpa"), [edu["description"]] if edu.get("description") else [],
                                       extra.get("notes", [])))
    for edu in content.get("extraEducation", []):
        schools.append(education_block(edu["school"], edu["degree"], edu["field"], edu["start"], edu["end"],
                                       edu.get("gpa"), [], edu.get("notes", [])))
    if schools:
        sections["education"] = section("Education", "".join(schools))

    groups = [f"{e(name)}: {e(', '.join(skills))}" for name, skills in content["skillGroups"]]
    sections["skills"] = section("Skills", bullets(groups))

    if profile["languages"]:
        langs = [f"{e(l['language'])}: {e(LANGUAGE_LEVELS.get(l['level'], l['level'].title()))}"
                 for l in profile["languages"]]
        sections["languages"] = section("Languages", bullets(langs))

    certs = [f"{date.fromisoformat(c['issued']).strftime('%d/%m/%Y')}: {e(c['name'])}"
             + (f" &ndash; {e(c['issuer'])}" if c.get("issuer") else "") for c in profile["certificates"]]
    certs += [e(c) for c in content.get("extraCertificates", [])]
    if certs:
        sections["certifications"] = section("Certifications", "".join(f"<p>{c}</p>" for c in certs))

    if profile["links"]:
        links = [f"{e(l['title'])}: {link(l['url'])}" for l in profile["links"]]
        sections["links"] = section("Links", bullets(links))

    order = content.get("order") or ["objective", "experience", "projects", "education", "skills",
                                     "languages", "certifications", "links"]
    body = "".join(sections[key] for key in order if key in sections)

    return TEMPLATE.format(title=e(f"{profile['name']} - CV"), name=e(profile["name"]), contact=contact,
                           availability=e(availability), initials=e(initials(profile["name"])), body=body)


def education_block(school, degree, field, start, end, gpa, descriptions, notes) -> str:
    lines = [f"<p class=\"entry-head\">- {e(school)}</p>",
             f"<p>{e(degree)} of {e(field)} | {mon_year(start)} &ndash; {mon_year(end)}</p>"]
    if gpa:
        lines.append(f"<p>GPA: {e(gpa)}</p>")
    lines += [f"<p>{e(text)}</p>" for text in [*descriptions, *notes]]
    return f'<div class="entry keep">{"".join(lines)}</div>'


TEMPLATE = """<!DOCTYPE html>
<html lang="en"><head><meta charset="utf-8"><title>{title}</title>
<style>
  /* Zero page margin so the banner and footer band bleed to the edges. The table's thead/tfoot
     spacers repeat on every printed page and keep the text clear of the top edge and the band. */
  @page {{ size: A4; margin: 0; }}
  * {{ box-sizing: border-box; -webkit-print-color-adjust: exact; print-color-adjust: exact; }}
  html, body {{ margin: 0; padding: 0; }}
  body {{ font-family: "Times New Roman", Times, serif; font-size: 11.5pt; line-height: 1.38; color: #111; }}
  a {{ color: inherit; text-decoration: none; }}
  .banner {{ position: relative; height: 54mm; margin-bottom: -6mm; overflow: hidden;
    background:
      radial-gradient(ellipse 34mm 14mm at 12% 22%, rgba(255,255,255,.95), rgba(255,255,255,0) 70%),
      radial-gradient(ellipse 46mm 16mm at 38% 12%, rgba(255,255,255,.85), rgba(255,255,255,0) 70%),
      radial-gradient(ellipse 40mm 13mm at 62% 30%, rgba(255,255,255,.80), rgba(255,255,255,0) 70%),
      radial-gradient(ellipse 52mm 18mm at 22% 92%, rgba(255,255,255,.95), rgba(255,255,255,0) 72%),
      radial-gradient(ellipse 60mm 16mm at 70% 96%, rgba(255,255,255,.90), rgba(255,255,255,0) 72%),
      radial-gradient(ellipse 36mm 12mm at 95% 60%, rgba(255,255,255,.85), rgba(255,255,255,0) 70%),
      linear-gradient(180deg, #8fc3ea 0%, #b6d9f3 45%, #e3f1fb 100%); }}
  .namebox {{ position: absolute; left: 19mm; top: 13mm; width: 131mm; padding: 6mm 7mm;
    background: rgba(107, 128, 145, .82); color: #fff; font-weight: bold; }}
  .namebox .name {{ color: #a9d6f8; font-size: 13pt; margin-bottom: 1.5mm; }}
  .namebox .line {{ font-size: 11pt; line-height: 1.25; }}
  .nw {{ white-space: nowrap; }}
  .photo {{ position: absolute; right: 15mm; top: 0; width: 37mm; height: 51mm;
    border: 2.2mm solid #7f8f9d; border-top: 0; background: linear-gradient(160deg, #f4f8fb, #d8e6f0);
    display: flex; align-items: center; justify-content: center; }}
  .photo span {{ font-size: 30pt; font-weight: bold; color: #6b8091; letter-spacing: 1mm; }}
  table.page {{ width: 100%; border-collapse: collapse; }}
  table.page td {{ padding: 0; }}
  .top-space {{ height: 12mm; }}
  .bottom-space {{ height: 24mm; }}
  main {{ padding: 0 19mm; }}
  section {{ margin-top: 1.5mm; }}
  h2 {{ font-size: 12pt; font-weight: normal; margin: 0 0 3mm 0; padding-bottom: 2mm;
    border-bottom: .9mm solid #9fd2f6; break-after: avoid; }}
  h2 .tri {{ color: #8cc8f1; font-size: 10pt; }}
  p {{ margin: 0; }}
  ul {{ margin: 0; padding-left: 9mm; list-style: disc; }}
  ul.sub {{ padding-left: 8mm; list-style: circle; }}
  li {{ break-inside: avoid; }}
  .entry {{ margin-bottom: 1mm; }}
  .entry.keep {{ break-inside: avoid; }}
  .entry-head {{ break-after: avoid; }}
  .footer {{ position: fixed; left: 0; right: 0; bottom: 0; height: 15mm; background: #9dcbee; }}
</style></head>
<body>
  <div class="banner">
    <div class="namebox">
      <div class="name">{name}</div>
      <div class="line">{contact}</div>
      <div class="line">Availability: {availability}</div>
    </div>
    <div class="photo"><span>{initials}</span></div>
  </div>
  <table class="page">
    <thead><tr><td><div class="top-space"></div></td></tr></thead>
    <tfoot><tr><td><div class="bottom-space"></div></td></tr></tfoot>
    <tbody><tr><td><main>{body}</main></td></tr></tbody>
  </table>
  <div class="footer"></div>
</body></html>
"""


def find_browser() -> str:
    for candidate in BROWSERS:
        path = shutil.which(candidate) or (candidate if Path(candidate).is_file() else None)
        if path:
            return path
    fail("Microsoft Edge or Google Chrome is needed to print the PDFs.")
    return ""


def print_pdf(browser: str, html_file: Path, pdf_file: Path) -> None:
    pdf_file.parent.mkdir(parents=True, exist_ok=True)
    if pdf_file.exists():
        pdf_file.unlink()
    with tempfile.TemporaryDirectory() as profile_dir:
        subprocess.run([browser, "--headless=new", "--disable-gpu", "--no-first-run", "--no-pdf-header-footer",
                        f"--user-data-dir={profile_dir}", f"--print-to-pdf={pdf_file}", html_file.as_uri()],
                       capture_output=True, timeout=120)
    if not pdf_file.is_file() or pdf_file.read_bytes()[:4] != b"%PDF":
        fail(f"printing {html_file.name} did not produce a PDF.")


def main() -> None:
    content = json.loads(CONTENT_FILE.read_text(encoding="utf-8"))
    profiles = load_profiles()

    errors = []
    for profile in profiles:
        entry_content = content.get(str(profile["cvId"]))
        if entry_content is None:
            errors.append(f"CV {profile['cvId']} ({profile['name']}): no entry in cv-content.json")
            continue
        errors += [f"CV {profile['cvId']} ({profile['name']}): {msg}" for msg in validate(profile, entry_content)]
    if errors:
        fail("cv-content.json does not fit the profiles:\n  " + "\n  ".join(errors))

    browser = find_browser()
    keep_html = "--keep-html" in sys.argv
    work_dir = Path(tempfile.mkdtemp(prefix="rms-cvs-"))
    expected = set()
    for profile in profiles:
        html_file = work_dir / f"{profile['cvId']}.html"
        html_file.write_text(render(profile, content[str(profile["cvId"])]), encoding="utf-8")
        pdf_file = OUT_DIR / str(profile["candidateId"]) / profile["fileName"]
        print_pdf(browser, html_file, pdf_file)
        expected.add(pdf_file)
        print(f"{profile['cvId']}  {pdf_file.relative_to(ROOT)}  {pdf_file.stat().st_size:,} bytes")

    for stale in OUT_DIR.rglob("*.pdf"):
        if stale not in expected:
            stale.unlink()
            print(f"removed stale {stale.relative_to(ROOT)}")
    if keep_html:
        print(f"HTML kept in {work_dir}")
    else:
        shutil.rmtree(work_dir, ignore_errors=True)
    print(f"{len(expected)} CVs written to {OUT_DIR.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
