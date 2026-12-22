"""Render the Vietnamese CV fixtures used by test_cv_parser.py (HTML -> PDF with headless Edge/Chrome).

The seeded CVs all share one English, single-column template, so these cover what they do not:
Vietnamese headings and dates, a two-column layout with a sidebar, and a CV without any headings.
Run once after editing the HTML below:  python services/ai-matching/tests/fixtures/make_fixtures.py
"""
import shutil
import subprocess
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
BROWSERS = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Google\Chrome\Application\chrome.exe",
    "msedge", "google-chrome", "chromium", "chrome",
]

STYLE = """<style>@page { size: A4; margin: 14mm; } body { font-family: Arial, sans-serif; font-size: 11pt; }
h1 { font-size: 20pt; margin: 0; } h2 { font-size: 12.5pt; text-transform: uppercase; border-bottom: 1px solid #999;
margin: 12px 0 4px; } p, li { margin: 2px 0; } .row { display: flex; justify-content: space-between; }</style>"""

SINGLE = f"""<!DOCTYPE html><html lang="vi"><head><meta charset="utf-8">{STYLE}</head><body>
<h1>Nguyễn Thị Hương</h1>
<p>Lập trình viên Java</p>
<p>Email: huong.nguyen@example.vn | Điện thoại: 0912 345 678 | Quận 3, TP. Hồ Chí Minh</p>
<p>Ngày sinh: 12/05/1998 | Giới tính: Nữ</p>
<h2>Mục tiêu nghề nghiệp</h2>
<p>Trở thành lập trình viên backend Java vững vàng, xây dựng các hệ thống thanh toán ổn định và dễ bảo trì,
đóng góp vào sản phẩm phục vụ hàng triệu người dùng.</p>
<h2>Kinh nghiệm làm việc</h2>
<div class="row"><b>Công ty Cổ phần Phần mềm Sông Hàn</b><span>03/2022 - nay</span></div>
<p>Lập trình viên Backend</p>
<ul><li>Phát triển các API thanh toán bằng Java, Spring Boot và PostgreSQL cho ví điện tử.</li>
<li>Viết kiểm thử đơn vị với JUnit, nâng độ bao phủ mã lên 85%.</li></ul>
<div class="row"><b>Công ty TNHH Giải pháp Số Miền Trung</b><span>Tháng 6/2021 - Tháng 2/2022</span></div>
<p>Thực tập sinh Java</p>
<ul><li>Hỗ trợ xây dựng module quản lý kho bằng Spring MVC và MySQL.</li></ul>
<h2>Học vấn</h2>
<p><b>Trường Đại học Bách khoa - Đại học Đà Nẵng</b> (2016 - 2021)</p>
<p>Kỹ sư Công nghệ Thông tin</p>
<p>GPA: 3.2/4</p>
<h2>Kỹ năng</h2>
<ul><li>Ngôn ngữ: Java, SQL</li><li>Framework: Spring Boot, Spring Data JPA, Hibernate</li>
<li>Cơ sở dữ liệu: PostgreSQL, MySQL, Redis</li><li>Công cụ: Git, Docker, Jenkins</li></ul>
<h2>Chứng chỉ</h2>
<p>Oracle Certified Professional, Java SE 11 Developer (2023)</p>
<h2>Sở thích</h2>
<p>Đọc sách, chạy bộ, du lịch.</p>
</body></html>"""

TWO_COLUMN = f"""<!DOCTYPE html><html lang="vi"><head><meta charset="utf-8">{STYLE}
<style>.page {{ display: flex; gap: 22px; }} .side {{ width: 32%; background: #eef2f6; padding: 8px; }}
.main {{ width: 68%; }}</style></head><body>
<h1>Trần Minh Quân</h1>
<p>Chuyên viên Phân tích Dữ liệu</p>
<div class="page">
<div class="side">
<h2>Liên hệ</h2>
<p>quan.tran@example.vn</p><p>+84 987 654 321</p><p>Hà Nội</p>
<h2>Kỹ năng</h2>
<ul><li>SQL</li><li>Python</li><li>Power BI</li><li>Excel nâng cao</li><li>Pandas</li><li>Thống kê mô tả</li></ul>
<h2>Ngoại ngữ</h2>
<p>Tiếng Anh: IELTS 6.5</p>
</div>
<div class="main">
<h2>Giới thiệu</h2>
<p>Chuyên viên phân tích dữ liệu với 3 năm kinh nghiệm trong ngành bán lẻ, xây dựng báo cáo doanh thu
và dự báo nhu cầu giúp đội kinh doanh ra quyết định nhanh hơn.</p>
<h2>Kinh nghiệm</h2>
<p><b>Chuyên viên Phân tích Dữ liệu</b> | Công ty Bán lẻ Thành Công | 01/2023 - Hiện tại</p>
<ul><li>Xây dựng 20 dashboard Power BI theo dõi doanh thu theo cửa hàng và ngành hàng.</li>
<li>Viết truy vấn SQL tổng hợp dữ liệu bán hàng hằng ngày cho 150 cửa hàng.</li></ul>
<p><b>Nhân viên Báo cáo</b> | Siêu thị Hà Thành | 07/2021 - 12/2022</p>
<ul><li>Lập báo cáo tồn kho hằng tuần bằng Excel và Python.</li></ul>
<h2>Học vấn</h2>
<p>Cử nhân Thống kê Kinh tế - Đại học Kinh tế Quốc dân (2017 - 2021)</p>
</div>
</div>
</body></html>"""

NO_HEADINGS = f"""<!DOCTYPE html><html lang="vi"><head><meta charset="utf-8">{STYLE}</head><body>
<h1>Lê Hoàng Nam</h1>
<p>Nhân viên Kinh doanh Phần mềm</p>
<p>nam.le@example.vn - 0903 111 222</p>
<p>Tôi có 4 năm kinh nghiệm bán giải pháp phần mềm quản lý cho doanh nghiệp vừa và nhỏ, quản lý danh mục
40 khách hàng và đạt 120% chỉ tiêu doanh số năm 2023.</p>
<p>Nhân viên Kinh doanh tại Công ty Phần mềm An Phát, 01/2021 - nay: tìm kiếm khách hàng mới, trình bày
giải pháp ERP, đàm phán hợp đồng và chăm sóc khách hàng sau bán.</p>
<p>Thành thạo CRM, Salesforce, kỹ năng đàm phán và thuyết trình.</p>
<p>Cử nhân Quản trị Kinh doanh, Đại học Kinh tế TP. Hồ Chí Minh.</p>
</body></html>"""


def browser() -> str:
    for candidate in BROWSERS:
        path = shutil.which(candidate) or (candidate if Path(candidate).exists() else None)
        if path:
            return path
    raise SystemExit("Needs Microsoft Edge or Google Chrome")


def render(html: str, target: Path) -> None:
    with tempfile.TemporaryDirectory() as tmp:
        source = Path(tmp) / "cv.html"
        source.write_text(html, encoding="utf-8")
        subprocess.run([browser(), "--headless", "--disable-gpu", "--no-pdf-header-footer",
                        f"--user-data-dir={tmp}/profile", f"--print-to-pdf={target}", source.as_uri()],
                       check=True, capture_output=True, timeout=120)
    print("wrote", target)


if __name__ == "__main__":
    render(SINGLE, HERE / "vi_single_column.pdf")
    render(TWO_COLUMN, HERE / "vi_two_column.pdf")
    render(NO_HEADINGS, HERE / "vi_no_headings.pdf")
