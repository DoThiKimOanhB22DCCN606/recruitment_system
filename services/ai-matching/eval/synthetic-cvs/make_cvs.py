"""Render the synthetic evaluation CVs as PDFs that look like the seeded ones.

The people, companies and contact details in content-*.json are invented. The page template and section
layout come from infra/minio/generate-cvs.py, so the PDFs match the seeded CVs;
Vietnamese CVs get Vietnamese headings. Nothing here is loaded into the database, and the PDFs stay out
of infra/minio/cvs/ because generate-cvs.py deletes files it does not know there.

Usage (from services/ai-matching):  python eval/synthetic-cvs/make_cvs.py [--check]
  --check  only validate the content and re-parse the PDFs that exist
Needs Microsoft Edge or Google Chrome; pymupdf and websockets come with the service's requirements.
"""
from __future__ import annotations

import base64
import importlib.util
import json
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request
from datetime import date
from pathlib import Path

import pymupdf
from websockets.sync.client import connect

HERE = Path(__file__).resolve().parent
SERVICE = HERE.parent.parent
PDF_DIR = HERE / "pdf"
AS_OF = date(2026, 12, 25)      # "present" in the CVs; keeps the checks stable over time

sys.path.insert(0, str(SERVICE))
import cv_parser  # noqa: E402

_spec = importlib.util.spec_from_file_location("seed_cvs", SERVICE.parent.parent / "infra/minio/generate-cvs.py")
seed = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(seed)

WORDS = {
    "vi": {"objective": "Mục tiêu nghề nghiệp", "experience": "Kinh nghiệm làm việc", "projects": "Dự án",
           "education": "Học vấn", "skills": "Kỹ năng", "languages": "Ngoại ngữ", "certifications": "Chứng chỉ",
           "links": "Liên kết", "tech": "Công cụ", "team": "Nhóm", "size": "Số người", "now": "Hiện tại",
           "available": "Hình thức", "full_time": "Toàn thời gian | Làm việc tại {city}", "degree": "{degree} {field}"},
    "en": {"objective": "Objective", "experience": "Experience", "projects": "Projects", "education": "Education",
           "skills": "Skills", "languages": "Languages", "certifications": "Certifications", "links": "Links",
           "tech": "Technologies", "team": "Team", "size": "Team size", "now": "Present",
           "available": "Availability", "full_time": "Full-time | Onsite in {city}", "degree": "{degree} of {field}"},
}
YEARS = {"INTERN": (0, 1), "JUNIOR": (0.8, 2.2), "MID": (2, 5.1), "SENIOR": (5, 11)}
REQUIRED = ("id", "lang", "name", "family", "level", "city", "title", "objective", "jobs", "edu", "skills")


def load() -> list[dict]:
    return [cv for name in ("content-tech.json", "content-business.json")
            for cv in json.loads((HERE / name).read_text(encoding="utf-8"))]


def slug(name: str) -> str:
    return "_".join(cv_parser.fold(name).title().split())


def pdf_path(cv: dict) -> Path:
    return PDF_DIR / f"{cv['id']}_{slug(cv['name'])}_CV.pdf"


def month(value: str) -> date:
    m, y = value.split("/")
    return date(int(y), int(m), 1)


def years(cv: dict) -> float:
    periods = [{"start": f"{month(j['start']):%Y-%m}", "end": j["end"] and f"{month(j['end']):%Y-%m}"} for j in cv["jobs"]]
    return cv_parser.experience_years(periods, AS_OF)


def problems(cvs: list[dict]) -> list[str]:
    out = []
    for key in ("id", "name", "objective"):
        if len({cv[key] for cv in cvs}) != len(cvs):
            out.append(f"two CVs share the same {key}")
    for cv in cvs:
        who = f"{cv.get('id')} {cv.get('name')}"
        out += [f"{who}: '{key}' is missing" for key in REQUIRED if key not in cv]
        for job in cv["jobs"]:
            if month(job["start"]) > (month(job["end"]) if job["end"] else AS_OF):
                out.append(f"{who}: {job['company']} ends before it starts")
        low, high = YEARS[cv["level"]]
        if "case" not in cv and not low <= years(cv) <= high:
            out.append(f"{who}: {cv['level']} with {years(cv)} years of experience")
    return out


def render(cv: dict) -> str:
    w = WORDS[cv["lang"]]
    e, bullets = seed.e, seed.bullets

    def period(item: dict) -> str:
        return f"{item['start']} – {item['end'] or w['now']}"

    def tech(item: dict) -> list[str]:
        return [f"{w['tech']}: {e(', '.join(item['tech']))}."] if item.get("tech") else []

    jobs = [seed.entry(e(j["company"]), tech(j) + ([f"{w['team']}: {e(j['team'])}"] if j.get("team") else []),
                       f"{j['title']} ({period(j)})", j["bullets"]) for j in cv["jobs"]]
    projects = [seed.entry(e(p["name"]), ([f"{w['size']}: {e(p['team'])}"] if p.get("team") else []) + tech(p),
                           f"{p['role']} ({p['period']})", p["bullets"]) for p in cv.get("projects", [])]
    schools = [f'<div class="entry keep"><p class="entry-head">- {e(s["school"])}</p>'
               f'<p>{e(w["degree"].format(**s))} | {period(s)}</p>'
               + (f'<p>GPA: {e(s["gpa"])}</p>' if s.get("gpa") else "") + "</div>" for s in cv["edu"]]
    bodies = [
        ("objective", f"<p>{e(cv['objective'])}</p>"), ("experience", "".join(jobs)), ("projects", "".join(projects)),
        ("education", "".join(schools)),
        ("skills", bullets([f"{e(group)}: {e(', '.join(items))}" for group, items in cv["skills"]])),
        ("languages", bullets([e(x) for x in cv.get("langs", [])])),
        ("certifications", "".join(f"<p>{e(x)}</p>" for x in cv.get("certs", []))),
        ("links", bullets([f"{e(title)}: {seed.link(url)}" for title, url in cv.get("links", [])])),
    ]
    email = f"{slug(cv['name']).lower().replace('_', '.')}@example.com"
    phone = f"+84-900-200-{cv['id'] - 95000:03d}"
    page = seed.TEMPLATE.format(
        title=e(f"{cv['name']} - CV"), name=e(cv["name"]), initials=e(seed.initials(cv["name"])),
        contact=" &ndash; ".join(f'<span class="nw">{e(x)}</span>' for x in (cv["title"], cv["city"], email, phone)),
        availability=e(w["full_time"].format(city=cv["city"])),
        body="".join(seed.section(w[key], body) for key, body in bodies if body))
    return page.replace("Availability:", f"{w['available']}:").replace('<html lang="en">', f'<html lang="{cv["lang"]}">')


class Printer:
    """One headless browser that prints page after page; starting a browser per CV takes minutes."""

    def __init__(self, browser: str, work: Path):
        profile = work / "profile"
        self.process = subprocess.Popen(
            [browser, "--headless=new", "--disable-gpu", "--no-first-run", "--remote-debugging-port=0",
             f"--user-data-dir={profile}", "about:blank"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        try:
            port_file, deadline = profile / "DevToolsActivePort", time.monotonic() + 40
            while not (port_file.exists() and port_file.read_text().strip()):
                if time.monotonic() > deadline:
                    raise SystemExit("the browser did not start")
                time.sleep(0.1)
            port = port_file.read_text().split()[0]
            with urllib.request.urlopen(f"http://127.0.0.1:{port}/json/list", timeout=10) as reply:
                page = next(target for target in json.load(reply) if target["type"] == "page")
            self.connection = connect(page["webSocketDebuggerUrl"], max_size=None)
            self.socket = self.connection.__enter__()
            self.sent = 0
            self.call("Page.enable")
        except BaseException:
            self.process.kill()
            raise

    def call(self, method: str, wait_for: str | None = None, **params) -> dict:
        self.sent += 1
        self.socket.send(json.dumps({"id": self.sent, "method": method, "params": params}))
        result, seen = None, wait_for is None
        while result is None or not seen:
            message = json.loads(self.socket.recv(timeout=30))
            if message.get("id") == self.sent:
                if "error" in message:
                    raise RuntimeError(f"{method}: {message['error']}")
                result = message["result"]
            seen = seen or message.get("method") == wait_for
        return result

    def pdf(self, source: Path) -> bytes:
        self.call("Page.navigate", wait_for="Page.loadEventFired", url=source.as_uri())
        return base64.b64decode(self.call("Page.printToPDF", printBackground=True, preferCSSPageSize=True)["data"])

    def close(self) -> None:
        try:
            self.call("Browser.close")
            self.process.wait(15)
        except Exception:
            self.process.kill()


def make(printer: Printer, work: Path, cv: dict) -> None:
    source, done = work / f"{cv['id']}.html", work / f"{cv['id']}.pdf"
    source.write_text(render(cv), encoding="utf-8")
    # The metadata does not show on the page, but marks the file as test data.
    with pymupdf.open(stream=printer.pdf(source), filetype="pdf") as doc:
        doc.set_metadata({**doc.metadata, "keywords": "synthetic evaluation data", "subject": "Invented person"})
        doc.save(done, garbage=3, deflate=True)
    shutil.move(done, pdf_path(cv))        # never leave a half-written PDF behind


def check(cv: dict) -> tuple[list[str], int, str]:
    """Re-read the PDF the way the system does and compare with what was written."""
    who, data = f"{cv['id']} {cv['name']}", pdf_path(cv).read_bytes()
    result = cv_parser.parse_cv(data, cv["name"])
    if result["status"] != cv_parser.STATUS_OK:
        return [f"{who}: unreadable ({result['reason']})"], 0, ""
    text = {s["key"]: s["text"] for s in result["sections"]}
    found, norm = [], cv_parser.fold
    if norm(text.get("headline", "")) != norm(re.sub(r"\(.*?\)", "", cv["title"])) and \
            norm(text.get("headline", "")) != norm(cv["title"]):
        found.append(f"{who}: headline read as '{text.get('headline')}'")
    for job in cv["jobs"]:
        if norm(job["title"]) not in norm(text.get("experienceTitles", "")):
            found.append(f"{who}: job title '{job['title']}' not found in '{text.get('experienceTitles')}'")
    if len(result["periods"]) != len(cv["jobs"]):
        found.append(f"{who}: {len(result['periods'])} job periods read, expected {len(cv['jobs'])}")
    wanted = {norm(s) for _, items in cv["skills"] for s in items}
    missing = wanted - {norm(s) for s in result["skills"]}
    if missing:
        found.append(f"{who}: skills not read: {sorted(missing)}")
    if "education" not in text or "summary" not in text:
        found.append(f"{who}: education or objective not read")
    with pymupdf.open(stream=data, filetype="pdf") as doc:
        pages = len(doc)
    return found, pages, ". ".join(s["text"] for s in result["sections"] if s["scored"])


def main() -> None:
    cvs = load()
    errors = problems(cvs)
    if errors:
        sys.exit("content problems:\n  " + "\n  ".join(errors))
    if "--check" not in sys.argv:
        PDF_DIR.mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="rms-synthetic-", ignore_cleanup_errors=True) as work:
            printer = Printer(seed.find_browser(), Path(work))
            try:
                for cv in cvs:
                    make(printer, Path(work), cv)
            finally:
                printer.close()
    checked = [check(cv) for cv in cvs]
    issues = [issue for found, _, _ in checked for issue in found]
    languages = {lang: sum(cv["lang"] == lang for cv in cvs) for lang in WORDS}
    levels = {level: sum(cv["level"] == level for cv in cvs) for level in YEARS}
    pages = [p for _, p, _ in checked]
    print(f"{len(cvs)} CVs in {PDF_DIR.name}/: {languages}, {levels}, {len({cv['family'] for cv in cvs})} job families, "
          f"{min(pages)}-{max(pages)} pages")
    print(f"{len(issues)} parsing issues" + "".join(f"\n  {issue}" for issue in issues))


if __name__ == "__main__":
    main()
