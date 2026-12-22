"""Tests for cv_parser: golden checks on the seeded and Vietnamese CVs, plus generated edge cases.

Run from services/ai-matching:  python -m pytest -q
"""
import sys
import types
from datetime import date
from pathlib import Path

import pymupdf
import pytest

_stub = types.ModuleType("sentence_transformers")
_stub.SentenceTransformer = object
sys.modules.setdefault("sentence_transformers", _stub)

import app as matching  # noqa: E402
import cv_parser  # noqa: E402
from cv_parser import clean, date_ranges, experience_years, parse_cv, quality_problem  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402

HERE = Path(__file__).resolve().parent
FIXTURES = HERE / "tests" / "fixtures"
SEEDED = HERE.parents[1] / "infra" / "minio" / "cvs"
TODAY = date(2026, 12, 15)
needs_seeded = pytest.mark.skipif(not SEEDED.exists(), reason="seeded CVs not available")


def parsed(path: Path, name: str | None = None) -> tuple[dict, dict]:
    result = parse_cv(path.read_bytes(), name)
    return result, {section["key"]: section["text"] for section in result["sections"]}


def all_text(result: dict) -> str:
    return " ".join(section["text"] for section in result["sections"])


def pdf_with_text(text: str) -> bytes:
    doc = pymupdf.open()
    page = doc.new_page()
    page.insert_textbox(pymupdf.Rect(50, 50, 550, 800), text, fontsize=11)
    return doc.tobytes()


# ---------------------------------------------------------------- seeded CVs (English template)

@needs_seeded
def test_seeded_cv_is_rebuilt_high_signal_first():
    result, sections = parsed(SEEDED / "91011" / "Giang_Vo_CV.pdf")
    assert result["status"] == "OK"
    assert [s["key"] for s in result["sections"]][:5] == ["headline", "skills", "experienceTitles", "education",
                                                         "summary"]
    assert sections["headline"] == "Java Spring Boot Developer"
    assert {"Java", "Spring Boot", "PostgreSQL", "JUnit"} <= set(result["skills"])
    assert sections["experienceTitles"] == "Backend Developer - Saigon Software"
    assert sections["education"] == "Bachelor of Software Engineering"
    assert "University" in sections["educationDetails"]
    assert experience_years(result["periods"], TODAY) == 2.0


@needs_seeded
def test_only_core_sections_are_scored():
    result, _ = parsed(SEEDED / "91011" / "Giang_Vo_CV.pdf")
    scored = [s["key"] for s in result["sections"] if s["scored"]]
    assert scored == ["headline", "skills", "experienceTitles", "education", "summary"]
    assert {"experienceDetails", "projects"} <= {s["key"] for s in result["sections"] if not s["scored"]}


@needs_seeded
def test_long_skills_list_is_capped_and_the_rest_kept_in_details():
    result, sections = parsed(SEEDED / "91021" / "Tam_Huynh_CV.pdf")
    assert len(result["skills"]) > cv_parser.MAX_SKILLS
    assert sections["skills"] == ", ".join(result["skills"][:cv_parser.MAX_SKILLS])
    assert sections["skillDetails"].startswith(", ".join(result["skills"][cv_parser.MAX_SKILLS:]))


@needs_seeded
def test_seeded_cvs_carry_no_contact_details_dates_or_name():
    for path in sorted(SEEDED.glob("*/*.pdf")):
        result = parse_cv(path.read_bytes())
        assert result["status"] == "OK", path
        text = all_text(result)
        assert "@" not in text and "http" not in text and "+84" not in text, path
        assert "Present" not in text and "Availability" not in text, path
        name = " ".join(path.stem.split("_")[:2])
        assert name not in text, path


@needs_seeded
def test_project_names_survive_link_removal():
    _, sections = parsed(SEEDED / "91011" / "Giang_Vo_CV.pdf")
    assert sections["projects"].startswith("Clinic Appointment Booking API. Team size")


@needs_seeded
def test_fresh_graduate_has_no_job_titles_and_no_experience():
    result, sections = parsed(SEEDED / "91013" / "Khoa_Dang_CV.pdf")
    assert "experienceTitles" not in sections
    assert experience_years(result["periods"], TODAY) == 0.0
    assert "Student Course Registration Web App" in sections["projects"]


@needs_seeded
def test_project_dates_do_not_count_as_work_experience():
    # Yen's projects run in 2025 alongside her job since 12/2023: only the job counts.
    result, _ = parsed(SEEDED / "91025" / "Yen_Chau_Portfolio_CV.pdf")
    assert result["periods"] == [{"start": "2023-12", "end": None}]


# ---------------------------------------------------------------- Vietnamese fixtures

def test_vietnamese_single_column_cv():
    result, sections = parsed(FIXTURES / "vi_single_column.pdf")
    assert result["status"] == "OK"
    assert sections["headline"] == "Lập trình viên Java"
    assert sections["experienceTitles"] == ("Lập trình viên Backend - Công ty Cổ phần Phần mềm Sông Hàn. "
                                            "Thực tập sinh Java - Công ty TNHH Giải pháp Số Miền Trung")
    assert sections["education"].startswith("Kỹ sư Công nghệ Thông tin")
    assert {"Java", "Spring Boot", "PostgreSQL"} <= set(result["skills"])
    assert experience_years(result["periods"], TODAY) == 5.5
    text = all_text(result)
    assert "Nguyễn Thị Hương" not in text and "0912" not in text and "Ngày sinh" not in text
    assert "Đọc sách" not in text  # hobbies are dropped


def test_two_column_cv_reads_sidebar_and_main_column_separately():
    result, sections = parsed(FIXTURES / "vi_two_column.pdf")
    assert result["skills"] == ["SQL", "Python", "Power BI", "Excel nâng cao", "Pandas", "Thống kê mô tả"]
    assert sections["headline"] == "Chuyên viên Phân tích Dữ liệu"  # name dropped without being told it
    assert sections["experienceTitles"] == ("Chuyên viên Phân tích Dữ liệu - Công ty Bán lẻ Thành Công. "
                                            "Nhân viên Báo cáo - Siêu thị Hà Thành")
    assert sections["education"] == "Cử nhân Thống kê Kinh tế - Đại học Kinh tế Quốc dân"
    assert experience_years(result["periods"], TODAY) == 5.4
    assert "Hà Nội" not in all_text(result) and "Trần Minh Quân" not in all_text(result)


def test_cv_without_headings_falls_back_to_one_content_section():
    result, sections = parsed(FIXTURES / "vi_no_headings.pdf")
    assert [s["key"] for s in result["sections"]] == ["headline", "content"]
    assert sections["headline"] == "Nhân viên Kinh doanh Phần mềm"
    assert "giải pháp ERP" in sections["content"] and "trình bày" in sections["content"]
    assert "Lê Hoàng Nam" not in sections["content"] and "0903" not in sections["content"]
    assert result["periods"] == [{"start": "2021-01", "end": None}]


def test_known_candidate_name_is_removed():
    result, _ = parsed(FIXTURES / "vi_single_column.pdf", "Nguyễn Thị Hương")
    assert "Nguyễn Thị Hương" not in all_text(result)


# ---------------------------------------------------------------- unreadable files

def test_image_only_pdf_is_unreadable():
    doc = pymupdf.open()
    page = doc.new_page()
    pixmap = pymupdf.Pixmap(pymupdf.csRGB, pymupdf.IRect(0, 0, 300, 400), 0)
    pixmap.clear_with(180)
    page.insert_image(page.rect, pixmap=pixmap)
    result = parse_cv(doc.tobytes())
    assert result["status"] == "UNREADABLE" and result["reason"] == "too_little_text"
    assert result["sections"] == []


def test_encrypted_pdf_is_unreadable():
    doc = pymupdf.open(stream=pdf_with_text("Java developer " * 40), filetype="pdf")
    data = doc.tobytes(encryption=pymupdf.PDF_ENCRYPT_AES_256, owner_pw="owner", user_pw="user")
    assert parse_cv(data)["reason"] == "encrypted"


def test_non_pdf_bytes_are_unreadable():
    assert parse_cv(b"not a pdf at all")["reason"] == "invalid_pdf"


def test_quality_gate_rejects_unmapped_and_legacy_font_text():
    assert quality_problem("�" * 20 + "a" * 400) == "unmapped_characters"
    assert quality_problem("Kinh nghiªm lµm vi®¶c " * 30) == "legacy_font_encoding"
    assert quality_problem("Kinh nghiệm làm việc tại công ty phần mềm " * 10) is None
    assert quality_problem("short") == "too_little_text"


# ---------------------------------------------------------------- dates and cleaning

@pytest.mark.parametrize("text, expected", [
    ("Backend Developer (12/2024 – Present)", [{"start": "2024-12", "end": None}]),
    ("03/2022 - nay", [{"start": "2022-03", "end": None}]),
    ("Tháng 6/2021 - Tháng 2/2022", [{"start": "2021-06", "end": "2022-02"}]),
    ("Sep 2017 – Jun 2021", [{"start": "2017-09", "end": "2021-06"}]),
    ("2017 - 2021", [{"start": "2017-01", "end": "2021-01"}]),
    ("từ 05/2019 đến 08/2020", [{"start": "2019-05", "end": "2020-08"}]),
    ("01/2023 - Hiện tại", [{"start": "2023-01", "end": None}]),
    ("13/2020 - 2021", []),
    ("2021 - 2019", []),
    ("Cut p95 from 900 ms to 180 ms, 35 REST endpoints", []),
])
def test_date_ranges(text, expected):
    assert date_ranges(text) == expected


def test_experience_years_merges_overlapping_periods():
    periods = [{"start": "2020-01", "end": "2022-01"}, {"start": "2021-01", "end": "2023-01"},
               {"start": "2024-01", "end": None}]
    assert experience_years(periods, date(2025, 1, 1)) == 4.0


def test_clean_removes_contacts_and_dates_but_keeps_tech_names():
    text = "Email: a.b@example.vn | 0912 345 678 | github.com/abc | Node.js, ASP.NET, C++ (2019 - 2021)"
    assert clean(text) == "Node.js, ASP.NET, C++"
    assert clean("Email: a.b@example.vn") == ""


# ---------------------------------------------------------------- endpoints

SECRET = "test-secret"


def api(monkeypatch) -> TestClient:
    monkeypatch.setenv("INTERNAL_SECRET", SECRET)
    return TestClient(matching.app)


def test_parse_endpoint_returns_sections(monkeypatch):
    response = api(monkeypatch).post(
        "/internal/cv/parse", content=(FIXTURES / "vi_single_column.pdf").read_bytes(),
        headers={"X-Internal-Secret": SECRET, "Content-Type": "application/pdf",
                 "X-Candidate-Name": "Nguy%E1%BB%85n%20Th%E1%BB%8B%20H%C6%B0%C6%A1ng"})
    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "OK" and body["parserVersion"] == cv_parser.PARSER_VERSION
    assert body["sections"][0] == {"key": "headline", "label": "Chức danh trong CV", "text": "Lập trình viên Java",
                                   "scored": True}


def test_parse_endpoint_requires_secret_and_limits_size(monkeypatch):
    client = api(monkeypatch)
    assert client.post("/internal/cv/parse", content=b"%PDF").status_code == 401
    too_big = b"0" * (matching.MAX_CV_BYTES + 1)
    assert client.post("/internal/cv/parse", content=too_big,
                       headers={"X-Internal-Secret": SECRET}).status_code == 413
    assert client.post("/internal/cv/parse", content=b"",
                       headers={"X-Internal-Secret": SECRET}).status_code == 422


def test_parser_info(monkeypatch):
    response = api(monkeypatch).get("/internal/cv/parser-info", headers={"X-Internal-Secret": SECRET})
    assert response.json() == {"parserVersion": cv_parser.PARSER_VERSION}
