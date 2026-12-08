# Đặc tả Use case — Hồ sơ ứng viên & Tin tuyển dụng

> **Hệ thống:** Recruitment Management System (RMS) — kiến trúc Microservices
> **Nguồn đặc tả:** trích xuất trực tiếp từ mã nguồn đang chạy của dự án (`services/`, `frontend/`, `shared/rms-common/`).
> **Căn cứ mã yêu cầu:** Bảng 2.1 (Yêu cầu chức năng) và Bảng 2.2 (Yêu cầu phi chức năng) trong *Báo cáo Đồ án Quản lý tuyển dụng*.
> **Định dạng bảng:** theo *Bảng 2.3 – Đặc tả use case khởi tạo yêu cầu tuyển dụng* và các bảng kế tiếp trong *Báo cáo Đồ án Quản lý tuyển dụng*.
> **Quy ước vai trò:** Quản trị viên hệ thống (SYS_ADMIN), Quản trị nhân sự (HR_ADMIN), Nhà tuyển dụng (RECRUITER), Ứng viên (CANDIDATE) — theo enum `com.rms.iam.entity.Role`.

### Quy ước sử dụng trong bảng

| Thuộc tính | Nội dung đặc tả |
|---|---|
| CSDL | PostgreSQL, mỗi dịch vụ dùng một schema riêng (`candidate_db`, `job_db`, `ats_db`…) được tạo bởi `infra/postgres/init.sh` |
| Token hợp lệ | JWT HS256 do IAM cấp; API Gateway xác thực, gỡ header `Authorization`, rồi chèn `X-User-Id`, `X-User-Role`, `X-Tenant-Id` vào request nội bộ |
| Kho lưu trữ tệp | SeaweedFS (S3-compatible), bucket `candidate-cvs` cho CV và `candidate-avatars` cho ảnh đại diện |
| Tin tuyển dụng công khai | Tin tuyển dụng ở trạng thái Đã đăng (PUBLISHED) hoặc Đã đóng (CLOSED) |

---

## 2.1.3.7. Quản lý hồ sơ ứng viên

### ● Cập nhật hồ sơ cá nhân

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép Ứng viên cập nhật hồ sơ cá nhân của chính mình gồm thông tin chung, học vấn, kinh nghiệm, kỹ năng, chứng chỉ, ngôn ngữ, liên kết portfolio, ảnh đại diện và trạng thái sẵn sàng tìm việc. |
| Mã yêu cầu | AUTH-02, UTIL-01, NFR-08 |
| Tác nhân | Ứng viên (CANDIDATE). |
| Điều kiện đầu vào | Tác nhân đã đăng nhập vào hệ thống và tài khoản còn hiệu lực. Token hợp lệ đã được Gateway xác thực và chuyển tiếp định danh người dùng xuống Candidate Service. Hồ sơ ứng viên có thể chưa tồn tại: lần truy cập đầu tiên hệ thống tự khởi tạo bản ghi hồ sơ với giá trị mặc định. |
| Điều kiện đầu ra | Thông tin hồ sơ và các nhóm thông tin con được cập nhật và lưu vào CSDL. Ảnh đại diện mới được lưu vào kho lưu trữ tệp và bản ảnh cũ được xoá. Trạng thái sẵn sàng tìm việc và thời điểm hết hạn được cập nhật tương ứng. |
| Kịch bản | 1. Tác nhân truy cập chức năng Hồ sơ cá nhân.<br><br>2. Hệ thống hiển thị thông tin hiện tại của hồ sơ gồm ảnh đại diện, họ và tên, email, số điện thoại, chức danh mong muốn, địa chỉ, giới thiệu bản thân, khối học vấn, khối kinh nghiệm, khối kỹ năng và công tắc Sẵn sàng tìm việc.<br><br>3. Tác nhân bấm Thêm ở từng khối để thêm một dòng học vấn, kinh nghiệm hoặc kỹ năng, hoặc bấm biểu tượng thùng rác để xoá một dòng.<br><br>4. Tác nhân bấm nút Tải ảnh đại diện hoặc Thay ảnh đại diện và chọn file ảnh từ máy.<br><br>5. Hệ thống kiểm tra file ảnh gồm file không rỗng, dung lượng không vượt quá 2 MB và định dạng PNG hoặc JPEG được xác định bằng chữ ký 8 byte đầu file.<br><br>6. Tác nhân chỉnh sửa nội dung các trường và nhấn Lưu hồ sơ.<br><br>7. Hệ thống kiểm tra tính hợp lệ của dữ liệu.<br>● Họ và tên, email bắt buộc và email đúng định dạng.<br>● Ngày sinh phải nằm trong quá khứ.<br>● Học vấn: trường Trường bắt buộc.<br>● Kinh nghiệm: trường Công ty và Vị trí bắt buộc.<br>● Kỹ năng: tên kỹ năng bắt buộc và phải thuộc danh mục kỹ năng định sẵn; tên trùng lặp không phân biệt hoa thường chỉ giữ một.<br>● Chứng chỉ: trường Tên bắt buộc. Ngôn ngữ: trường Ngôn ngữ bắt buộc. Portfolio: trường URL bắt buộc.<br><br>8. Hệ thống thay thế toàn bộ danh sách con của ứng viên theo dữ liệu vừa nhập và lưu hồ sơ vào CSDL.<br><br>9. Hệ thống lưu ảnh đại diện vào bucket candidate-avatars, xoá ảnh cũ nếu có và cập nhật đường dẫn ảnh trong hồ sơ.<br><br>10. Hệ thống làm mới dữ liệu hiển thị và thông báo lưu hồ sơ thành công.<br><br>11. Tác nhân bật công tắc Sẵn sàng tìm việc. Hệ thống đặt trạng thái tìm việc là Đang tìm việc, đặt thời điểm hết hạn bằng thời điểm hiện tại cộng số ngày yêu cầu mặc định là 30 ngày, và xoá cờ đã gửi cảnh báo hết hạn.<br><br>12. Tác nhân tắt công tắc Sẵn sàng tìm việc. Hệ thống đặt trạng thái tìm việc là Không tìm việc và xoá thời điểm hết hạn. |
| Ngoại lệ | 5a. File ảnh rỗng hoặc vượt quá 2 MB: hệ thống từ chối, thông báo “Avatar must be at most 2 MB”.<br><br>5b. File ảnh không phải PNG hoặc JPEG: hệ thống từ chối, thông báo “Only PNG and JPEG avatars are supported”.<br><br>5c. Không đọc được nội dung file ảnh: hệ thống từ chối, thông báo “Cannot read avatar”.<br><br>7a. Hệ thống hiển thị thông báo lỗi tại các trường dữ liệu nhập sai hoặc bỏ trống. Ví dụ: trường họ tên và email để trống báo lỗi trường bắt buộc; email sai định dạng báo lỗi định dạng email; ngày sinh không ở quá khứ báo lỗi ngày sinh; kỹ năng không có trong danh mục báo lỗi “Unknown skill: \<tên\>. Skills must be selected from the predefined catalog.”<br><br>9a. Xoá ảnh đại diện cũ không thành công: hệ thống ghi cảnh báo vào log nhưng vẫn hoàn tất cập nhật.<br><br>9b. Lỗi khi lưu ảnh đại diện mới: hệ thống xoá file vừa tải lên kho lưu trữ để tránh rác rồi trả lỗi. |
| Luồng thay thế | 4a. Tác nhân bấm nút Xoá ảnh đại diện trên ảnh đang hiển thị: hệ thống xoá file ảnh khỏi kho lưu trữ, đặt đường dẫn ảnh thành rỗng và cập nhật hồ sơ.<br><br>6a. Tác nhân không nhấn Lưu hồ sơ mà chuyển sang màn hình khác: các thay đổi chưa lưu bị bỏ qua.<br><br>11a. Tác nhân không bật công tắc Sẵn sàng tìm việc: hồ sơ vẫn hiển thị bình thường và không ảnh hưởng tới quyền xem tin tuyển dụng công khai. |

_Bảng 2.16. Đặc tả use case cập nhật hồ sơ cá nhân_

---

### ● Xem và xuất hồ sơ ứng viên

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép xem hồ sơ ứng viên và xuất dữ liệu hồ sơ ra định dạng JSON để ứng viên chủ động nắm giữ dữ liệu cá nhân của mình. Đồng thời cho phép bộ phận tuyển dụng xem hồ sơ ứng viên đã ứng tuyển trên bảng quy trình tuyển dụng và tải CV. |
| Mã yêu cầu | AUTH-02, CAN-03, UTIL-02, NFR-03, NFR-05 |
| Tác nhân | Ứng viên (CANDIDATE) — xem và xuất hồ sơ của chính mình.<br><br>Nhà tuyển dụng (RECRUITER), Quản trị nhân sự (HR_ADMIN) — xem hồ sơ ứng viên ứng tuyển cho vị trí thuộc doanh nghiệp của tác nhân. |
| Điều kiện đầu vào | Tác nhân đã đăng nhập vào hệ thống.<br><br>Đối với bộ phận tuyển dụng: tài khoản thuộc một doanh nghiệp và vị trí tuyển dụng cần xem thuộc doanh nghiệp đó.<br><br>Đối với ứng viên: hồ sơ ứng viên đã được tạo, tự khởi tạo ở lần truy cập đầu tiên. |
| Điều kiện đầu ra | Hồ sơ ứng viên được hiển thị đầy đủ gồm thông tin cá nhân, học vấn, kinh nghiệm, kỹ năng, chứng chỉ, ngôn ngữ, portfolio, ảnh đại diện và trạng thái sẵn sàng tìm việc.<br><br>Dữ liệu xuất gồm hồ sơ, danh sách CV kèm đường dẫn tải có thời hạn và thời điểm xuất.<br><br>Trên bảng quy trình tuyển dụng, mỗi hồ sơ ứng viên hiển thị tên, email, tên file CV và cho phép mở hoặc tải CV. |
| Kịch bản | 1. Tác nhân là ứng viên truy cập chức năng Hồ sơ cá nhân.<br><br>2. Hệ thống hiển thị đầy đủ thông tin hồ sơ của ứng viên.<br><br>3. Tác nhân truy cập chức năng CV của tôi. Hệ thống hiển thị danh sách CV đã tải lên, mỗi CV gồm tên file, dung lượng, thời điểm tải lên, nút mở, nút đặt mặc định và nút xoá; CV mặc định được đánh dấu.<br><br>4. Tác nhân thực hiện yêu cầu xuất dữ liệu cá nhân.<br><br>5. Hệ thống trả về tệp JSON gồm hồ sơ đầy đủ, danh sách CV kèm đường dẫn tải có thời hạn và thời điểm xuất dữ liệu.<br><br>6. Tác nhân là bộ phận tuyển dụng mở chức năng Quy trình ATS của một tin tuyển dụng.<br><br>7. Hệ thống hiển thị bảng tuyển dụng gồm các giai đoạn New, Screening, Interviewing, Offered, Hired và Rejected cùng các hồ sơ tương ứng.<br><br>8. Tác nhân chọn một hồ sơ và bấm biểu tượng mở CV.<br><br>9. Hệ thống kiểm tra quyền truy cập: hồ sơ ứng viên phải thuộc doanh nghiệp của tác nhân.<br><br>10. Hệ thống tải CV từ kho lưu trữ tệp và trả về nội dung file kèm kiểu nội dung và tên file đã chuẩn hoá.<br><br>11. Tác nhân xem lịch sử chuyển bước của hồ sơ. Hệ thống hiển thị bước trước, bước sau, người thực hiện, ghi chú và thời điểm thay đổi.<br><br>12. Tác nhân mở danh sách ứng viên được xếp hạng theo mức độ phù hợp. Hệ thống tính điểm phù hợp giữa hồ sơ ứng viên và mô tả vị trí bằng dịch vụ AI rồi sắp xếp theo điểm giảm dần. |
| Ngoại lệ | 5a. Không tìm thấy hồ sơ ứng viên: hệ thống tự khởi tạo hồ sơ với giá trị mặc định và trả về hồ sơ mặc định.<br><br>3a. Ứng viên chưa tải lên CV nào: hệ thống hiển thị “Bạn chưa tải lên CV nào”.<br><br>3b. Ứng viên bấm nút mở CV: hệ thống cấp đường dẫn tải có thời hạn 15 phút trỏ thẳng tới kho lưu trữ tệp.<br><br>7a. Vị trí tuyển dụng chưa có hồ sơ ứng tuyển: hệ thống hiển thị “Chưa có ứng viên ứng tuyển”.<br><br>9a. Hồ sơ ứng viên thuộc doanh nghiệp khác: hệ thống từ chối với thông báo “Application belongs to another tenant” và ghi nhận một bản ghi kiểm toán truy cập chéo doanh nghiệp.<br><br>10a. Không tìm thấy CV: hệ thống thông báo “Application CV was not found”.<br><br>10b. Không tải được nội dung CV: hệ thống thông báo “Could not retrieve the application CV”.<br><br>10c. Không xác định được kiểu nội dung của CV: hệ thống suy ra từ phần mở rộng tên file và chỉ cho phép các định dạng PDF, DOC, DOCX.<br><br>12a. Dịch vụ AI không phản hồi: hệ thống ghi cảnh báo vào log; bảng quy trình vẫn hiển thị bình thường.<br><br>7b. Candidate Service tạm thời không sẵn sàng: hệ thống vẫn hiển thị hồ sơ ứng tuyển nhưng không kèm tên và email ứng viên thay vì báo lỗi. |
| Luồng thay thế | 2a. Ứng viên thực hiện yêu cầu xoá tài khoản thay vì xuất dữ liệu: hệ thống tắt trạng thái tìm việc và thu hồi quyền truy cập tài khoản; sau 30 ngày, tác vụ định kỳ chạy lúc 03:00 UTC hằng ngày sẽ ẩn danh hồ sơ và xoá toàn bộ file CV trong kho lưu trữ tệp. |

_Bảng 2.17. Đặc tả use case xem và xuất hồ sơ ứng viên_

---

## 2.1.3.8. Quản lý tin tuyển dụng

### ● Khởi tạo tin tuyển dụng

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép bộ phận tuyển dụng khởi tạo một tin tuyển dụng mới. Tin tuyển dụng được tạo ở trạng thái Nháp và chỉ được công khai sau khi trải qua bước duyệt. |
| Mã yêu cầu | JOB-01, NFR-05 |
| Tác nhân | Nhà tuyển dụng (RECRUITER), Quản trị nhân sự (HR_ADMIN). |
| Điều kiện đầu vào | Tác nhân đã đăng nhập vào hệ thống và tài khoản được xác thực. Tác nhân phải thuộc một doanh nghiệp. Hồ sơ doanh nghiệp đã được thiết lập và còn hiệu lực. Không bắt buộc: tin tuyển dụng trước đó đã được tạo với một mã khóa idempotency để tránh tạo trùng. |
| Điều kiện đầu ra | Tin tuyển dụng mới được lưu vào CSDL ở trạng thái Nháp. Lịch sử trạng thái ghi nhận thay đổi đầu tiên từ Không có sang Nháp. Hệ thống tạo sẵn các bước quy trình tuyển dụng mặc định cho tin tuyển dụng. Sự kiện tin tuyển dụng được tạo được phát đi để các dịch vụ khác xử lý. |
| Kịch bản | 1. Tác nhân truy cập chức năng Quản lý tin tuyển dụng.<br><br>2. Hệ thống hiển thị danh sách tin tuyển dụng của doanh nghiệp, mỗi dòng gồm tiêu đề, địa điểm, trạng thái và cột thao tác.<br><br>3. Tác nhân nhấn nút Tạo tin mới.<br><br>4. Hệ thống hiển thị form Tạo tin tuyển dụng mới gồm các trường.<br>● Tiêu đề tin tuyển dụng, bắt buộc.<br>● Hạn tuyển, để trống thì tự đóng sau 30 ngày kể từ khi đăng tin.<br>● Mô tả công việc, bắt buộc.<br>● Yêu cầu, Quyền lợi.<br>● Địa điểm, bắt buộc.<br>● Lương tối thiểu, Lương tối đa.<br>● Loại hình, bắt buộc. Kinh nghiệm, Số lượng tuyển, Hình thức làm việc.<br>● Kỹ năng, Tags, nhập cách nhau bởi dấu phẩy.<br><br>5. Tác nhân điền đầy đủ thông tin và nhấn nút Tạo tin (Nháp).<br><br>6. Hệ thống kiểm tra tính hợp lệ của dữ liệu.<br>● Tất cả các trường bắt buộc đã được điền gồm tiêu đề, mô tả công việc, địa điểm và loại hình.<br>● Số lượng tuyển tối thiểu là 1.<br>● Hạn tuyển phải nằm trong tương lai.<br>● Mức lương tối thiểu không được vượt quá mức lương tối đa.<br>● Danh mục tin tuyển dụng nếu chọn phải tồn tại.<br><br>7. Hệ thống xác định thông tin doanh nghiệp từ doanh nghiệp của tác nhân.<br><br>8. Hệ thống lưu tin tuyển dụng vào CSDL với trạng thái Nháp và thời điểm đăng tin để trống.<br><br>9. Hệ thống ghi một bản ghi lịch sử trạng thái từ Không có sang Nháp kèm ghi chú “Job created with initial status: DRAFT”.<br><br>10. Hệ thống yêu cầu ATS Service tạo các bước quy trình tuyển dụng mặc định cho tin tuyển dụng gồm New, Screening, Interviewing, Offered, Hired và Rejected.<br><br>11. Hệ thống phát sự kiện tin tuyển dụng được tạo gồm mã tin tuyển dụng, doanh nghiệp, tiêu đề và mã người tạo.<br><br>12. Hệ thống thông báo tạo tin tuyển dụng thành công và chuyển về màn hình danh sách tin tuyển dụng. |
| Ngoại lệ | 6a. Hệ thống hiển thị thông báo lỗi tại các trường dữ liệu nhập sai hoặc bỏ trống. Ví dụ: trường tiêu đề, mô tả công việc, địa điểm để trống báo lỗi trường bắt buộc; trường loại hình để trống báo lỗi trường bắt buộc; trường số lượng tuyển nhập ký tự chữ hoặc nhỏ hơn 1 báo lỗi định dạng số; trường hạn tuyển nhập ngày trong quá khứ báo lỗi “Recruitment deadline must be in the future”; lương tối thiểu lớn hơn lương tối đa báo lỗi “Minimum salary cannot exceed maximum salary”.<br><br>6b. Tác nhân không thuộc doanh nghiệp nào: hệ thống từ chối, thông báo “Tenant ID is required to create a job”.<br><br>6c. Danh mục tin tuyển dụng không tồn tại: hệ thống thông báo “Category not found: \<mã\>”.<br><br>7a. Không lấy được hồ sơ doanh nghiệp: hệ thống thông báo “Company profile is unavailable for tenant \<mã\>” và không tạo tin tuyển dụng.<br><br>11a. Phát sự kiện thất bại: hệ thống ghi cảnh báo vào log và tiếp tục quy trình, không làm thất bại thao tác tạo tin. |
| Luồng thay thế | 5a. Tác nhân rời khỏi form mà không lưu: hệ thống không lưu dữ liệu.<br><br>6b. Yêu cầu tạo tin tuyển dụng đã được gửi trong vòng 24 giờ với cùng mã khóa idempotency: hệ thống từ chối yêu cầu lặp lại với thông báo “Duplicate request detected for idempotency key”.<br><br>8a. Tin tuyển dụng ở trạng thái Nháp: hệ thống không đưa tin vào chỉ mục tìm kiếm nên tin không xuất hiện trên màn hình tìm kiếm việc làm công khai. |

_Bảng 2.18. Đặc tả use case khởi tạo tin tuyển dụng_

---

### ● Duyệt tin tuyển dụng (chỉ Quản trị nhân sự)

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép Quản trị nhân sự xem xét và phê duyệt hoặc từ chối các tin tuyển dụng đang chờ duyệt, đồng thời phát sinh thông báo kết quả cho người gửi duyệt. |
| Mã yêu cầu | JOB-02, AUTH-06, COMM-03 |
| Tác nhân | Quản trị nhân sự (HR_ADMIN). |
| Điều kiện đầu vào | Tác nhân đã đăng nhập vào hệ thống với vai trò Quản trị nhân sự. Tin tuyển dụng đã ở trạng thái Chờ duyệt do một Nhà tuyển dụng gửi lên trước đó. Tin tuyển dụng thuộc doanh nghiệp của tác nhân. |
| Điều kiện đầu ra | Trạng thái tin tuyển dụng được cập nhật thành Đã đăng khi duyệt hoặc trở về Nháp kèm lý do khi từ chối. Lịch sử trạng thái ghi nhận người thực hiện và ghi chú. Tin tuyển dụng được duyệt trở thành công khai và xuất hiện trong kết quả tìm kiếm việc làm. Thông báo kết quả phê duyệt được gửi tới Nhà tuyển dụng đã gửi duyệt. |
| Kịch bản | 1. Tác nhân truy cập chức năng Duyệt tin tuyển dụng.<br><br>2. Hệ thống hiển thị danh sách các tin tuyển dụng đang ở trạng thái Chờ duyệt, mỗi dòng gồm tiêu đề, địa điểm và trạng thái.<br><br>3. Tác nhân xem xét thông tin tin tuyển dụng và nhấn nút Duyệt.<br><br>4. Hệ thống kiểm tra tính hợp lệ của việc chuyển trạng thái gồm chuyển từ Chờ duyệt sang Đã đăng là hợp lệ và tác nhân có vai trò Quản trị nhân sự.<br><br>5. Hệ thống đặt trạng thái tin tuyển dụng thành Đã đăng và ghi nhận thời điểm đăng tin.<br><br>6. Nếu tin tuyển dụng chưa có hạn tuyển, hệ thống tự đặt hạn tuyển bằng thời điểm đăng tin cộng 30 ngày.<br><br>7. Hệ thống lưu thay đổi vào CSDL và đồng bộ tin tuyển dụng vào chỉ mục tìm kiếm.<br><br>8. Hệ thống ghi một bản ghi lịch sử trạng thái từ Chờ duyệt sang Đã đăng kèm người thực hiện và ghi chú.<br><br>9. Hệ thống phát sự kiện kết quả phê duyệt gồm mã tin tuyển dụng, doanh nghiệp, mã Nhà tuyển dụng, kết quả là Đã duyệt hoặc Bị từ chối và ghi chú.<br><br>10. Hệ thống làm mới danh sách và thông báo duyệt thành công. |
| Ngoại lệ | 4a. Tác nhân không có vai trò Quản trị nhân sự: hệ thống từ chối với thông báo “Only HR_ADMIN can approve jobs”.<br><br>4b. Không tồn tại chuyển đổi trạng thái hợp lệ từ trạng thái hiện tại, ví dụ tin đã Đóng: hệ thống thông báo “Cannot transition job \<mã\> from \<trạng thái hiện tại\> to \<trạng thái đích\>”.<br><br>6a. Hạn tuyển đã cấu hình nằm trong quá khứ: hệ thống từ chối với thông báo “Recruitment deadline must be in the future”.<br><br>8a. Không tìm thấy tin tuyển dụng thuộc doanh nghiệp của tác nhân: hệ thống thông báo “Job not found for this tenant: \<mã\>”.<br><br>9a. Phát sự kiện thất bại: hệ thống ghi cảnh báo vào log và tiếp tục quy trình, không làm thất bại thao tác duyệt.<br><br>7a. Đồng bộ chỉ mục tìm kiếm thất bại: hệ thống ghi cảnh báo vào log, thay đổi trạng thái vẫn được lưu.<br><br>2a. Không có tin tuyển dụng nào đang chờ duyệt: hệ thống hiển thị “Không có tin nào đang chờ duyệt”. |
| Luồng thay thế | 3a. Tác nhân nhấn nút Từ chối.<br>● Hệ thống kiểm tra tác nhân có vai trò Quản trị nhân sự.<br>● Hệ thống yêu cầu nhập lý do từ chối, trường này bắt buộc.<br>● Nếu lý do để trống, hệ thống trả lỗi “Rejection reason is required when rejecting a job”.<br>● Hệ thống đặt trạng thái tin tuyển dụng trở về Nháp và ghi lịch sử từ Chờ duyệt sang Nháp kèm lý do.<br>● Hệ thống phát sự kiện kết quả phê duyệt với kết quả Bị từ chối và lý do từ chối.<br><br>3b. Tác nhân mở tin tuyển dụng để xem chi tiết trước khi quyết định: hệ thống hiển thị toàn bộ nội dung tin tuyển dụng. |

_Bảng 2.19. Đặc tả use case duyệt tin tuyển dụng_

---

### ● Cập nhật trạng thái tin tuyển dụng

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép thay đổi trạng thái của một tin tuyển dụng theo ma trận chuyển trạng thái được quy định, bao gồm gửi duyệt, đăng tin, đóng tin và tự động đóng khi hết hạn. |
| Mã yêu cầu | JOB-02, AUTH-06, COMM-03 |
| Tác nhân | Nhà tuyển dụng (RECRUITER) — gửi duyệt tin tuyển dụng.<br><br>Quản trị nhân sự (HR_ADMIN) — đăng tin, đóng tin.<br><br>Hệ thống — tự động đóng tin tuyển dụng quá hạn. |
| Điều kiện đầu vào | Tác nhân đã đăng nhập vào hệ thống. Tin tuyển dụng thuộc doanh nghiệp của tác nhân. Chuyển trạng thái nằm trong ma trận chuyển trạng thái được phép. Đối với thao tác từ chối, lý do từ chối là bắt buộc. |
| Điều kiện đầu ra | Trạng thái tin tuyển dụng được cập nhật và lưu vào CSDL. Lịch sử trạng thái ghi nhận trạng thái trước, trạng thái sau, người thực hiện, ghi chú và thời điểm thay đổi. Thời điểm đăng tin được ghi nhận khi chuyển sang Đã đăng và thời điểm đóng tin được ghi nhận khi chuyển sang Đã đóng. Tin tuyển dụng được đồng bộ vào hoặc gỡ khỏi chỉ mục tìm kiếm tương ứng trạng thái. |
| Kịch bản | 1. Tác nhân truy cập chức năng Quản lý tin tuyển dụng.<br><br>2. Hệ thống hiển thị danh sách tin tuyển dụng của doanh nghiệp kèm trạng thái hiện tại của từng tin.<br><br>3. Tác nhân thực hiện thao tác trạng thái tương ứng với trạng thái hiện tại.<br>● Nhà tuyển dụng nhấn biểu tượng Gửi duyệt trên tin tuyển dụng ở trạng thái Nháp.<br>● Quản trị nhân sự nhấn biểu tượng Publish trên tin tuyển dụng ở trạng thái Nháp.<br>● Quản trị nhân sự nhấn nút Dừng tuyển trên tin tuyển dụng ở trạng thái Đã đăng.<br><br>4. Hệ thống kiểm tra ma trận chuyển trạng thái và quyền của tác nhân.<br>● Nháp sang Chờ duyệt: hợp lệ với Nhà tuyển dụng.<br>● Nháp sang Đã đăng: hợp lệ, chỉ Quản trị nhân sự.<br>● Chờ duyệt sang Đã đăng: hợp lệ, chỉ Quản trị nhân sự.<br>● Chờ duyệt sang Nháp: hợp lệ, chỉ Quản trị nhân sự, bắt buộc có lý do.<br>● Đã đăng sang Đã đóng: hợp lệ, chỉ Quản trị nhân sự.<br>● Đã đóng: không có chuyển trạng thái hợp lệ nào.<br><br>5. Hệ thống cập nhật trạng thái tin tuyển dụng.<br><br>6. Nếu chuyển sang Đã đăng, hệ thống ghi nhận thời điểm đăng tin; nếu chưa có hạn tuyển thì đặt hạn tuyển bằng thời điểm đăng tin cộng 30 ngày; nếu hạn tuyển đã qua thì từ chối.<br><br>7. Nếu chuyển sang Đã đóng, hệ thống ghi nhận thời điểm đóng tin.<br><br>8. Hệ thống lưu thay đổi vào CSDL và đồng bộ chỉ mục tìm kiếm. Trạng thái Đã đăng hoặc Đã đóng thì đưa tin vào chỉ mục tìm kiếm; trạng thái Nháp hoặc Chờ duyệt thì gỡ tin khỏi chỉ mục tìm kiếm.<br><br>9. Hệ thống ghi một bản ghi lịch sử trạng thái chứa trạng thái trước, trạng thái sau, người thực hiện và ghi chú.<br><br>10. Nếu chuyển ra khỏi trạng thái Chờ duyệt, hệ thống phát sự kiện kết quả phê duyệt để thông báo cho Nhà tuyển dụng đã gửi duyệt.<br><br>11. Hệ thống làm mới danh sách và hiển thị kết quả. |
| Ngoại lệ | 4a. Chuyển trạng thái không nằm trong ma trận cho phép: hệ thống thông báo “Cannot transition job \<mã\> from \<trạng thái hiện tại\> to \<trạng thái đích\>”.<br><br>4b. Tác nhân không có quyền thực hiện thao tác: hệ thống từ chối với các thông báo “Only HR_ADMIN can approve jobs”, “Only HR_ADMIN can publish a draft directly”, “Only HR_ADMIN can reject jobs” hoặc “Only HR_ADMIN can close jobs”.<br><br>4c. Chuyển từ Chờ duyệt về Nháp mà không có lý do: hệ thống trả lỗi “Rejection reason is required when rejecting a job”.<br><br>6a. Hạn tuyển nằm trong quá khứ: hệ thống trả lỗi “Recruitment deadline must be in the future”.<br><br>8a. Không tìm thấy tin tuyển dụng thuộc doanh nghiệp của tác nhân: hệ thống thông báo “Job not found for this tenant: \<mã\>”.<br><br>8b. Đồng bộ chỉ mục tìm kiếm thất bại: hệ thống ghi cảnh báo vào log, thay đổi trạng thái vẫn được lưu.<br><br>10a. Phát sự kiện thất bại: hệ thống ghi cảnh báo vào log và tiếp tục quy trình. |
| Luồng thay thế | 3a. Tác nhân xác nhận Dừng tuyển: hệ thống hiển thị hộp thoại xác nhận “Dừng tuyển vị trí \<tiêu đề\>? Các hồ sơ đã nộp vẫn được giữ nguyên.” và chỉ thực hiện khi tác nhân xác nhận.<br><br>3b. Tin tuyển dụng ở trạng thái Chờ duyệt hoặc Đã đóng: hệ thống khóa biểu tượng chỉnh sửa, tác nhân không thể sửa tin tuyển dụng ở hai trạng thái này và hệ thống trả lỗi “Job cannot be edited in status \<trạng thái\>”.<br><br>11a. Tin tuyển dụng ở trạng thái Đã đăng đã qua thời điểm hạn tuyển: tác vụ định kỳ chạy mỗi phút theo múi giờ Asia/Ho_Chi_Minh sẽ chuyển trạng thái sang Đã đóng, ghi nhận thời điểm đóng tin, ghi lịch sử với ghi chú “Auto-closed: expiry date reached” và đồng bộ lại chỉ mục tìm kiếm. |

_Bảng 2.20. Đặc tả use case cập nhật trạng thái tin tuyển dụng_

---

### ● Xem danh sách tin tuyển dụng

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép xem danh sách tin tuyển dụng và tìm kiếm, lọc tin tuyển dụng phù hợp. Nhà tuyển dụng xem được toàn bộ tin tuyển dụng của doanh nghiệp trong mọi trạng thái, còn ứng viên và khách chưa đăng nhập chỉ xem được tin đã công khai và tin đã đóng. |
| Mã yêu cầu | JOB-03, NFR-03 |
| Tác nhân | Tất cả (khách chưa đăng nhập, Ứng viên, Nhà tuyển dụng, Quản trị nhân sự, Quản trị viên hệ thống). |
| Điều kiện đầu vào | Đối với danh sách công khai: không yêu cầu đăng nhập.<br><br>Đối với danh sách của bộ phận tuyển dụng: tác nhân đã đăng nhập với vai trò Nhà tuyển dụng hoặc Quản trị nhân sự và thuộc một doanh nghiệp.<br><br>Đối với tìm kiếm: các bộ lọc do người dùng nhập, không bắt buộc. |
| Điều kiện đầu ra | Danh sách tin tuyển dụng hiển thị theo từng trang kèm tổng số trang. Mỗi tin tuyển dụng hiển thị tiêu đề, công ty, địa điểm, hình thức làm việc, loại hình, mức lương, tối đa 4 kỹ năng và trạng thái. Tin tuyển dụng đã đóng được đánh dấu “Vị trí này đã ngừng tuyển”. |
| Kịch bản | 1. Tác nhân truy cập chức năng Tìm kiếm việc làm.<br><br>2. Hệ thống hiển thị ô tìm kiếm với các bộ lọc gồm từ khoá theo tiêu đề và công ty, kỹ năng, địa điểm, loại hình, hình thức và sắp xếp.<br><br>3. Tác nhân nhập từ khoá, chọn bộ lọc và nhấn nút Tìm kiếm.<br><br>4. Hệ thống truy vấn chỉ mục tìm kiếm với các điều kiện.<br>● Chỉ xét tin tuyển dụng ở trạng thái Đã đăng hoặc Đã đóng.<br>● Từ khoá khớp trên tiêu đề, mô tả công việc hoặc yêu cầu công việc.<br>● Lọc theo kỹ năng, địa điểm, loại hình, mức kinh nghiệm, hình thức làm việc và danh mục.<br>● Lọc theo khoảng lương: mức lương tối thiểu yêu cầu không vượt quá mức lương tối đa của tin và mức lương tối đa yêu cầu không thấp hơn mức lương tối thiểu của tin.<br><br>5. Hệ thống sắp xếp kết quả. Sắp xếp theo mức lương thì theo mức lương tối đa; sắp xếp theo ngày đăng thì theo thời điểm đăng tin; sắp xếp theo mức độ liên quan, mặc định khi có từ khoá và không chọn sắp xếp, thì theo điểm liên quan rồi theo thời điểm đăng tin.<br><br>6. Hệ thống hiển thị danh sách kết quả phân trang, mỗi trang tối đa 50 bản ghi.<br><br>7. Tác nhân bấm vào một tin tuyển dụng. Hệ thống hiển thị màn hình chi tiết gồm tiêu đề, thông tin công ty, trạng thái, loại hình, mức kinh nghiệm, hình thức làm việc, mức lương, kỹ năng, mô tả công việc, yêu cầu và quyền lợi.<br><br>8. Tác nhân là bộ phận tuyển dụng truy cập chức năng Quản lý tin tuyển dụng. Hệ thống hiển thị toàn bộ tin tuyển dụng của doanh nghiệp ở mọi trạng thái gồm Nháp, Chờ duyệt, Đã đăng và Đã đóng, kèm cột thao tác theo vai trò.<br>● Nhà tuyển dụng: nút Quy trình ATS, biểu tượng Gửi duyệt với tin Nháp, biểu tượng chỉnh sửa, biểu tượng xoá với tin Nháp.<br>● Quản trị nhân sự: nút Quy trình ATS, biểu tượng Publish với tin Nháp, nút Dừng tuyển với tin Đã đăng, biểu tượng chỉnh sửa.<br><br>9. Tác nhân bấm biểu tượng chỉnh sửa. Hệ thống nạp nội dung tin tuyển dụng vào form, trong đó danh sách kỹ năng và tags được nối bằng dấu phẩy và mức lương được định dạng theo chuỗi hiển thị.<br><br>10. Tác nhân là ứng viên nhấn nút Ứng tuyển ngay. Hệ thống mở hộp thoại ứng tuyển để chọn CV và nhập thư điện tử ngỏ tối đa 2.000 ký tự. |
| Ngoại lệ | 4a. Không có tin tuyển dụng nào khớp bộ lọc: hệ thống hiển thị “Không tìm thấy việc làm phù hợp.”.<br><br>7a. Tác nhân truy cập tin tuyển dụng ở trạng thái Nháp hoặc Chờ duyệt và không thuộc doanh nghiệp sở hữu tin: hệ thống thông báo “Job not found or not published: \<mã\>”.<br><br>8a. Tài khoản bộ phận tuyển dụng không thuộc doanh nghiệp nào: hệ thống từ chối với thông báo “Employer account must belong to a tenant”.<br><br>10a. Tin tuyển dụng đã đóng: hệ thống hiển thị cảnh báo “Vị trí này đã ngừng tuyển. Các hồ sơ đã nộp vẫn được giữ nguyên.” và vô hiệu hoá nút ứng tuyển.<br><br>10b. Tài khoản bộ phận tuyển dụng: hệ thống vô hiệu hoá nút ứng tuyển kèm gợi ý “Tài khoản Nhà tuyển dụng không thể nộp đơn ứng tuyển”.<br><br>10c. Tài khoản chưa đăng nhập nhấn Ứng tuyển ngay: hệ thống chuyển hướng tới màn hình đăng nhập và ghi nhớ đường dẫn trở lại.<br><br>6a. Chỉ mục tìm kiếm không khả dụng: hệ thống ghi cảnh báo vào log; lần khởi động lại dịch vụ sẽ tự đồng bộ lại toàn bộ tin đã đăng và tin đã đóng vào chỉ mục. |
| Luồng thay thế | 3a. Tác nhân nhấn nút Tìm kiếm mà không thay đổi bộ lọc nào: hệ thống tải lại kết quả hiện tại.<br><br>3b. Tác nhân chuyển trang: hệ thống giữ nguyên bộ lọc và tải trang kế tiếp.<br><br>9a. Tác nhân nhấn Lưu thay đổi với tin tuyển dụng ở trạng thái Chờ duyệt hoặc Đã đóng: hệ thống từ chối với thông báo “Job cannot be edited in status \<trạng thái\>”. |

_Bảng 2.21. Đặc tả use case xem danh sách tin tuyển dụng_

---

## 2.1.3.9. Tìm kiếm, ứng tuyển và theo dõi hồ sơ

### ● Tìm kiếm và lọc việc làm

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép mọi người dùng, kể cả khách chưa đăng nhập, tìm kiếm và lọc các vị trí tuyển dụng đang công khai trên trang chủ nhằm tìm được việc làm phù hợp. |
| Mã yêu cầu | JOB-03, NFR-03 |
| Tác nhân | Tất cả (khách chưa đăng nhập, Ứng viên, Nhà tuyển dụng, Quản trị nhân sự). |
| Điều kiện đầu vào | Không yêu cầu đăng nhập: đường dẫn trang chủ và tra cứu tin tuyển dụng công khai nằm trong danh sách đường dẫn công khai của API Gateway.<br><br>Tác nhân đang ở chức năng Tìm kiếm việc làm. Với Quản trị viên hệ thống, hệ thống chuyển hướng sang màn hình quản lý doanh nghiệp thay vì màn hình tìm kiếm.<br><br>Các bộ lọc do người dùng nhập là không bắt buộc. |
| Điều kiện đầu ra | Danh sách tin tuyển dụng khớp điều kiện hiển thị dưới dạng thẻ, có phân trang theo tổng số trang và tổng số bản ghi. Mỗi thẻ gồm tên doanh nghiệp, logo, tiêu đề, hình thức làm việc, loại hình, mức lương và tối đa 4 kỹ năng. Tin tuyển dụng đã đóng được gắn nhãn “Vị trí này đã ngừng tuyển”. |
| Kịch bản | 1. Tác nhân truy cập trang chủ.<br><br>2. Hệ thống hiển thị chức năng Tìm kiếm việc làm với biểu mẫu lọc gồm các trường.<br>● Từ khoá, theo tiêu đề và công ty.<br>● Kỹ năng.<br>● Địa điểm.<br>● Loại hình, gồm Tất cả, Toàn thời gian, Bán thời gian, Hợp đồng, Thực tập.<br>● Hình thức, gồm Tất cả, Tại văn phòng, Linh hoạt, Từ xa.<br>● Sắp xếp, gồm Mới nhất và Mức lương.<br><br>3. Tác nhân nhập từ khoá, chọn bộ lọc và nhấn nút Tìm kiếm.<br><br>4. Hệ thống truy vấn chỉ mục tìm kiếm với các điều kiện.<br>● Chỉ xét tin tuyển dụng ở trạng thái Đã đăng hoặc Đã đóng.<br>● Từ khoá được so khớp theo kiểu chứa trên tiêu đề, mô tả công việc hoặc yêu cầu công việc.<br>● Trường Kỹ năng khớp chính xác một kỹ năng của tin; nếu không nhập kỹ năng thì bỏ qua điều kiện này.<br>● Địa điểm, loại hình, mức kinh nghiệm và hình thức làm việc khớp chính xác theo giá trị đã chọn.<br><br>5. Hệ thống sắp xếp kết quả. Chọn Mức lương thì sắp xếp giảm dần theo mức lương tối đa; chọn Mới nhất thì sắp xếp giảm dần theo thời điểm đăng tin; khi có từ khoá mà không chọn sắp xếp thì sắp xếp theo điểm liên quan rồi theo thời điểm đăng tin.<br><br>6. Hệ thống hiển thị danh sách kết quả phân trang; mỗi trang mặc định 10 bản ghi, giới hạn tối đa 50 bản ghi mỗi lần truy vấn.<br><br>7. Tác nhân thao tác trên danh sách kết quả.<br>● Bấm vào một thẻ tin tuyển dụng để mở trang chi tiết.<br>● Chuyển trang bằng thanh phân trang; bộ lọc được giữ nguyên.<br><br>8. Khi tải thẻ tin tuyển dụng, hệ thống lấy thông tin nhận diện doanh nghiệp theo doanh nghiệp sở hữu tin. Nếu không lấy được thương hiệu thì dùng tên công ty ghi trên tin; nếu cả hai đều trống thì hiển thị “Doanh nghiệp tuyển dụng”.<br><br>9. Với tin tuyển dụng đã đóng, hệ thống gắn nhãn “Vị trí này đã ngừng tuyển” trên thẻ nhưng vẫn hiển thị đầy đủ thông tin để tra cứu. |
| Ngoại lệ | 6a. Không có tin tuyển dụng nào khớp bộ lọc: hệ thống hiển thị “Không tìm thấy việc làm phù hợp.”.<br><br>6b. Chỉ mục tìm kiếm không phản hồi: hệ thống hiển thị trạng thái lỗi tải dữ liệu; lần khởi động lại dịch vụ sẽ tự đồng bộ lại toàn bộ tin đã đăng và tin đã đóng vào chỉ mục.<br><br>6c. Phản hồi tìm kiếm sai định dạng: hệ thống hiển thị lỗi “Không thể tải dữ liệu việc làm. Định dạng phản hồi không hợp lệ.”.<br><br>8a. Không lấy được thông tin nhận diện doanh nghiệp: hệ thống dùng tên công ty ghi trên tin; nếu không có thì hiển thị “Doanh nghiệp tuyển dụng” và ảnh đại diện dạng chữ cái đầu của tên. |
| Luồng thay thế | 3a. Tác nhân nhấn Tìm kiếm mà tham số lọc không thay đổi so với lần tìm trước: hệ thống tải lại kết quả hiện tại thay vì tạo truy vấn mới.<br><br>3b. Tác nhân đổi bất kỳ tham số lọc nào: hệ thống đặt lại về trang đầu tiên và thực hiện truy vấn mới.<br><br>3c. Tác nhân để trống toàn bộ bộ lọc: hệ thống trả về toàn bộ tin tuyển dụng đang công khai, sắp xếp theo thời điểm đăng tin giảm dần.<br><br>7a. Tác nhân chuyển trang: hệ thống truy vấn lại theo số trang mới và giữ nguyên các bộ lọc đang áp dụng. |

_Bảng 2.22. Đặc tả use case tìm kiếm và lọc việc làm_

---

### ● Xem chi tiết tin tuyển dụng

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép xem đầy đủ nội dung của một tin tuyển dụng gồm thông tin doanh nghiệp, thông tin công việc, mô tả, yêu cầu, quyền lợi và hành động ứng tuyển. |
| Mã yêu cầu | JOB-03, CAN-01 |
| Tác nhân | Tất cả (khách chưa đăng nhập, Ứng viên, Nhà tuyển dụng, Quản trị nhân sự). |
| Điều kiện đầu vào | Không yêu cầu đăng nhập đối với tin tuyển dụng công khai; đường dẫn trang chủ và tra cứu tin tuyển dụng công khai nằm trong danh sách đường dẫn công khai của API Gateway.<br><br>Tin tuyển dụng phải thuộc một trong hai nhóm sau: đã công khai, tức trạng thái Đã đăng hoặc Đã đóng, hoặc thuộc đúng doanh nghiệp của tác nhân đang đăng nhập.<br><br>Mã tin tuyển dụng hợp lệ theo đường dẫn. |
| Điều kiện đầu ra | Trang chi tiết tin tuyển dụng hiển thị thông tin doanh nghiệp, tiêu đề, trạng thái, các thuộc tính công việc, mức lương, kỹ năng, mô tả công việc, yêu cầu và quyền lợi.<br><br>Nút ứng tuyển hiển thị ở đúng một trong bốn trạng thái: mở ứng tuyển, đã ngừng tuyển, không dành cho bộ phận tuyển dụng, hoặc yêu cầu đăng nhập. |
| Kịch bản | 1. Tác nhân bấm vào một tin tuyển dụng từ danh sách kết quả tìm kiếm hoặc truy cập trực tiếp đường dẫn chi tiết của tin.<br><br>2. Hệ thống tra cứu tin tuyển dụng theo mã tin và danh tính của tác nhân.<br><br>3. Hệ thống kiểm tra quy tắc riêng tư đa doanh nghiệp.<br>● Nếu tác nhân thuộc đúng doanh nghiệp sở hữu tin thì hiển thị tin ở mọi trạng thái, gồm cả Nháp và Chờ duyệt.<br>● Nếu không thuộc doanh nghiệp sở hữu tin và tin không ở trạng thái Đã đăng hoặc Đã đóng thì từ chối truy cập.<br><br>4. Hệ thống hiển thị khối nhận diện doanh nghiệp gồm logo, tên doanh nghiệp và tiêu đề tin tuyển dụng; tên và logo lấy từ thông tin nhận diện doanh nghiệp, dự phòng bằng tên công ty ghi trên tin.<br><br>5. Hệ thống hiển thị nhãn trạng thái của tin tuyển dụng.<br><br>6. Với tin tuyển dụng đã đóng, hệ thống hiển thị cảnh báo “Vị trí này đã ngừng tuyển. Các hồ sơ đã nộp vẫn được giữ nguyên.”.<br><br>7. Hệ thống hiển thị các thuộc tính công việc dưới dạng nhãn gồm loại hình, mức kinh nghiệm, hình thức làm việc và mức lương dạng khoảng giá trị kèm đơn vị tiền tệ. Hình thức làm việc được tô màu khác nhau cho Từ xa và Linh hoạt.<br><br>8. Hệ thống hiển thị danh sách kỹ năng yêu cầu dưới dạng nhãn.<br><br>9. Hệ thống hiển thị nội dung Mô tả công việc, sau đó hiển thị Yêu cầu và Quyền lợi nếu tin tuyển dụng có nội dung tương ứng. Nội dung giữ nguyên xuống dòng gốc.<br><br>10. Hệ thống hiển thị nút ứng tuyển theo vai trò của tác nhân.<br>● Tin đã đóng: nút “Vị trí này đã ngừng tuyển” ở trạng thái vô hiệu hoá.<br>● Tác nhân là bộ phận tuyển dụng: nút “Ứng tuyển ngay” ở trạng thái vô hiệu hoá kèm gợi ý “Tài khoản Nhà tuyển dụng không thể nộp đơn ứng tuyển”.<br>● Tác nhân là ứng viên: nút “Ứng tuyển ngay” ở trạng thái hoạt động.<br>● Tác nhân chưa đăng nhập hoặc không thuộc nhóm trên: nút vô hiệu hoá kèm gợi ý “Chỉ tài khoản Candidate mới được nộp hồ sơ”. |
| Ngoại lệ | 2a. Không tìm thấy tin tuyển dụng: hệ thống thông báo “Job not found: \<mã\>” và hiển thị trạng thái lỗi.<br><br>3a. Tác nhân không thuộc doanh nghiệp sở hữu tin và tin đang ở trạng thái Nháp hoặc Chờ duyệt: hệ thống thông báo “Job not found or not published: \<mã\>” và hiển thị trạng thái lỗi để không làm lộ sự tồn tại của tin.<br><br>4a. Không lấy được thông tin nhận diện doanh nghiệp: hệ thống dùng tên công ty ghi trên tin; nếu không có thì hiển thị “Doanh nghiệp tuyển dụng”.<br><br>9a. Tin tuyển dụng không có trường Yêu cầu hoặc Quyền lợi: hệ thống ẩn hẳn khối tương ứng thay vì để trống.<br><br>2b. Lỗi khi tải chi tiết tin tuyển dụng: hệ thống hiển thị trạng thái lỗi tải trang chi tiết. |
| Luồng thay thế | 10a. Tác nhân là ứng viên nhấn Ứng tuyển ngay trên tin đang mở ứng tuyển: hệ thống mở hộp thoại ứng tuyển để chọn CV, tải lên CV mới và nhập thư giới thiệu, theo use case Ứng tuyển trực tiếp vào vị trí.<br><br>10b. Tác nhân chưa đăng nhập nhấn Ứng tuyển ngay trên tin đang mở ứng tuyển: hệ thống chuyển hướng tới màn hình đăng nhập và ghi nhớ đường dẫn chi tiết hiện tại để quay lại sau khi đăng nhập thành công.<br><br>10c. Tác nhân là bộ phận tuyển dụng: nút ứng tuyển vô hiệu hoá, hệ thống không mở hộp thoại ứng tuyển. |

_Bảng 2.23. Đặc tả use case xem chi tiết tin tuyển dụng_

---

### ● Ứng tuyển trực tiếp vào vị trí

| Thuộc tính | Nội dung đặc tả |
|---|---|
| Mục tiêu | Cho phép ứng viên nộp hồ sơ ứng tuyển trực tiếp vào một vị trí tuyển dụng đang công khai bằng CV có sẵn trong hồ sơ hoặc CV tải lên mới, và nhận phản hồi ngay sau khi nộp. |
| Mã yêu cầu | CAN-01, UTIL-01, NFR-08 |
| Tác nhân | Ứng viên (CANDIDATE). |
| Điều kiện đầu vào | Tác nhân đã đăng nhập vào hệ thống với vai trò Ứng viên; khách chưa đăng nhập được chuyển tới màn hình đăng nhập trước khi ứng tuyển.<br><br>Tin tuyển dụng đang mở ứng tuyển, tức ở trạng thái Đã đăng tại thời điểm hệ thống kiểm tra.<br><br>Ứng viên chưa nộp hồ sơ vào vị trí này trước đó.<br><br>CV được chọn thuộc sở hữu của ứng viên và đang tồn tại trong hồ sơ.<br><br>Hệ thống sinh một mã khóa idempotency duy nhất cho mỗi lần nộp hồ sơ. |
| Điều kiện đầu ra | Một hồ sơ ứng tuyển mới được tạo với trạng thái Đang xử lý, gắn với doanh nghiệp sở hữu tin tuyển dụng và giai đoạn đầu tiên của quy trình.<br><br>Lịch sử giai đoạn và nhật ký thao tác được ghi nhận. Mã idempotency được lưu gắn với hồ sơ vừa tạo.<br><br>Thông báo hồ sơ ứng tuyển mới được gửi tới bộ phận tuyển dụng của doanh nghiệp.<br><br>Ứng viên được thông báo “Nộp hồ sơ thành công!” và trạng thái nút ứng tuyển trên trang chi tiết chuyển sang “Đã nộp đơn ứng tuyển”. Hồ sơ mới xuất hiện trong danh sách hồ sơ ứng tuyển của ứng viên. |
| Kịch bản | 1. Ứng viên nhấn Ứng tuyển ngay trên trang chi tiết tin tuyển dụng đang mở ứng tuyển.<br><br>2. Hệ thống hiển thị hộp thoại “Ứng tuyển: \<tiêu đề tin\>” và tải danh sách CV của ứng viên.<br><br>3. Hệ thống hiển thị danh sách CV dưới dạng lựa chọn đơn, mỗi CV gồm tên file và dung lượng; CV mặc định được chọn sẵn. Nếu hồ sơ chưa có CV, hệ thống hiển thị lời nhắc “Bạn chưa có CV nào trong hồ sơ. Vui lòng tải lên CV bên dưới.”.<br><br>4. Ứng viên chọn CV và nhập thư giới thiệu nếu muốn. Trường thư giới thiệu là không bắt buộc, giới hạn 2.000 ký tự và hiển thị bộ đếm ký tự.<br><br>5. Ứng viên nhấn Nộp hồ sơ.<br><br>6. Hệ thống kiểm tra mã tin tuyển dụng và mã CV phải là số nguyên dương hợp lệ, sau đó gửi yêu cầu kèm mã idempotency.<br><br>7. Hệ thống kiểm tra tác nhân có vai trò Ứng viên và mã idempotency có mặt và đúng định dạng UUID.<br><br>8. Hệ thống tra cứu trạng thái tin tuyển dụng từ dịch vụ quản lý tin và chỉ chấp nhận tin ở trạng thái Đã đăng; từ trạng thái tin, hệ thống xác định doanh nghiệp sở hữu.<br><br>9. Hệ thống tra cứu CV được chọn và kiểm tra CV đang tồn tại, hợp lệ, đúng mã CV và thuộc đúng ứng viên đang đăng nhập.<br><br>10. Hệ thống kiểm tra ứng viên chưa từng nộp hồ sơ vào vị trí này.<br><br>11. Hệ thống bảo đảm quy trình tuyển dụng của tin đã có các giai đoạn, gồm New, Screening, Interviewing, Offered, Hired và Rejected; nếu chưa có thì tạo mới các giai đoạn này.<br><br>12. Hệ thống tạo hồ sơ ứng tuyển gồm doanh nghiệp, tin tuyển dụng, ứng viên, CV, thư giới thiệu, trạng thái Đang xử lý và giai đoạn đầu tiên là New.<br><br>13. Hệ thống ghi lịch sử giai đoạn từ trống sang New với ghi chú “Application submitted” và lưu mã idempotency gắn với hồ sơ vừa tạo.<br><br>14. Hệ thống lấy danh sách người phụ trách tuyển dụng đang hoạt động của doanh nghiệp, dự phòng bằng người tạo tin tuyển dụng, rồi gửi thông báo “Có hồ sơ ứng tuyển mới” kèm tên ứng viên và tên vị trí tới từng người.<br><br>15. Hệ thống hiển thị biểu tượng thành công với “Nộp hồ sơ thành công!” và thông điệp “Nhà tuyển dụng sẽ xem xét hồ sơ và liên hệ với bạn trong thời gian sớm nhất.”, đồng thời đổi trạng thái nút ứng tuyển thành “Đã nộp đơn ứng tuyển”. |
| Ngoại lệ | 5a. Ứng viên chưa chọn CV và hồ sơ chưa có CV nào: nút Nộp hồ sơ bị vô hiệu hoá. Nếu vẫn gửi, hệ thống yêu cầu “Vui lòng chọn hoặc tải lên một CV để ứng tuyển.”.<br><br>4a. Ứng viên nhấn Tải lên CV mới: hệ thống chỉ nhận tệp tối đa 5 MB và có chữ ký tệp bắt đầu bằng %PDF, tức chỉ chấp nhận PDF. Tệp vượt dung lượng bị từ chối với thông báo “File size exceeds 5MB limit”; tệp sai định dạng bị từ chối với thông báo “Invalid file format: only valid PDF files are permitted”; không đọc được tệp bị từ chối với thông báo “Could not read uploaded file content”.<br><br>4b. Hồ sơ ứng viên đã có 3 CV: hệ thống từ chối tải lên với thông báo “Maximum limit of 3 CVs reached”.<br><br>4c. Tải CV thất bại: hộp thoại hiển thị “Tải lên CV thất bại. Hỗ trợ tệp PDF, DOC, DOCX dưới 5MB.”.<br><br>6a. Mã tin tuyển dụng hoặc mã CV không hợp lệ: hệ thống thông báo “ID công việc hoặc CV không hợp lệ. Vui lòng tải lại trang và thử lại.”.<br><br>7a. Tác nhân không có vai trò Ứng viên: hệ thống từ chối yêu cầu.<br><br>7b. Thiếu mã idempotency: hệ thống thông báo “Idempotency-Key header is required”.<br><br>7c. Mã idempotency không phải UUID: hệ thống thông báo “Idempotency-Key must be a UUID”.<br><br>8a. Tin tuyển dụng không tồn tại: hệ thống báo yêu cầu chỉ được gửi tới tin đã công khai.<br><br>8b. Tin tuyển dụng không ở trạng thái Đã đăng, ví dụ đã đóng hoặc đang Nháp: hệ thống từ chối với thông báo “Application can only be submitted to a published job”.<br><br>9a. CV không thuộc ứng viên đang đăng nhập hoặc không hợp lệ: hệ thống từ chối với thông báo “The selected CV does not belong to the candidate”.<br><br>10a. Ứng viên đã nộp hồ sơ vào vị trí này: hệ thống từ chối với thông báo “Candidate has already applied to this job”; giao diện hiển thị “Bạn đã nộp hồ sơ ứng tuyển vào vị trí này trước đó.”.<br><br>10b. Hai yêu cầu trùng lặp được gửi đồng thời: ràng buộc duy nhất theo cặp tin tuyển dụng và ứng viên chặn bản ghi thứ hai và hệ thống trả cùng thông báo trùng hồ sơ ở mục 10a.<br><br>14a. Danh sách người phụ trách tuyển dụng rỗng và tin tuyển dụng không có người tạo: hệ thống bỏ qua bước gửi thông báo, không làm thất bại thao tác nộp hồ sơ.<br><br>14b. Gửi thông báo thất bại: hệ thống ghi cảnh báo vào log, hồ sơ ứng tuyển vẫn được lưu thành công.<br><br>15a. Lỗi khi tạo hồ sơ ứng tuyển: hệ thống không lưu hồ sơ và hiển thị “Nộp hồ sơ thất bại. Vui lòng kiểm tra lại.”. |
| Luồng thay thế | 3a. Ứng viên bấm Huỷ: hệ thống đóng hộp thoại và không gửi hồ sơ.<br><br>3b. Ứng viên dùng lại đúng mã idempotency của một lần nộp trước đó trong cùng phiên áp dụng: hệ thống trả về đúng hồ sơ đã tạo lần trước thay vì tạo bản ghi mới.<br><br>4a. Ứng viên tải lên CV mới trong hộp thoại: hệ thống lưu CV vào hồ sơ ứng viên, làm mới danh sách CV và tự chọn CV vừa tải lên.<br><br>15a. Hệ thống hiển thị màn hình thành công: ứng viên nhấn Đóng để thoát hộp thoại; trang chi tiết giữ trạng thái “Đã nộp đơn ứng tuyển”.<br><br>15b. Hồ sơ ứng tuyển đã tạo: ứng viên theo dõi tiến độ tại chức năng Hồ sơ ứng tuyển của tôi và có thể rút hồ sơ khi hồ sơ còn ở trạng thái Đang xử lý.<br><br>15c. Ứng viên rút hồ sơ đã nộp: hệ thống chuyển trạng thái hồ sơ sang Đã rút hồ sơ, ghi lịch sử giai đoạn và nhật ký thao tác, rồi gửi thông báo “Ứng viên đã rút hồ sơ” tới người tạo tin tuyển dụng. |

_Bảng 2.24. Đặc tả use case ứng tuyển trực tiếp vào vị trí_

---

## Phụ lục A. Đối chiếu Use case với API hiện thực

Dùng để đối chiếu đặc tả với mã nguồn khi kiểm thử và lập trình. Mọi đường dẫn đều đi qua API Gateway tại cổng 8080.

### A.1. Hồ sơ ứng viên — Candidate Service, cổng 8082, schema candidate_db

| Use case | Method | Đường dẫn | Quyền | Mã lỗi nghiệp vụ chính |
|---|---|---|---|---|
| Cập nhật hồ sơ cá nhân | PUT | /api/v1/candidate/profile | Đã xác thực; tác nhân luôn cập nhật hồ sơ của chính mình | ERR_VALIDATION_FAILED (400) |
| Cập nhật hồ sơ cá nhân | PUT | /api/v1/candidate/open-to-work | Đã xác thực; tác nhân luôn cập nhật hồ sơ của chính mình | ERR_VALIDATION_FAILED (400) |
| Cập nhật hồ sơ cá nhân | POST | /api/v1/candidate/avatar | CANDIDATE, kiểm tra tường minh | ERR_FILE_TOO_LARGE (400), ERR_INVALID_FILE_TYPE (400) |
| Cập nhật hồ sơ cá nhân | DELETE | /api/v1/candidate/avatar | CANDIDATE, kiểm tra tường minh | Không có |
| Cập nhật hồ sơ cá nhân | POST | /api/v1/candidate/cv | Đã xác thực; tác nhân luôn cập nhật hồ sơ của chính mình | ERR_FILE_TOO_LARGE, ERR_INVALID_FILE_TYPE, ERR_CV_LIMIT_EXCEEDED |
| Cập nhật hồ sơ cá nhân | PUT | /api/v1/candidate/cv/{id}/default | Đã xác thực; sở hữu CV được kiểm tra | ERR_RESOURCE_NOT_FOUND (404) |
| Cập nhật hồ sơ cá nhân | DELETE | /api/v1/candidate/cv/{id} | Đã xác thực; sở hữu CV được kiểm tra | ERR_CV_IN_USE (409), ERR_SERVICE_UNAVAILABLE (503) |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/candidate/profile | Đã xác thực | Không có |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/candidate/profile/export | Đã xác thực | Không có |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/candidate/cvs | Đã xác thực | Không có |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/candidate/avatar | CANDIDATE, kiểm tra tường minh | 404 khi chưa có ảnh |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/candidate/recommendations | CANDIDATE, kiểm tra tường minh | Không có |
| Xem và xuất hồ sơ ứng viên | DELETE | /api/v1/candidate/account | Đã xác thực | Không có |

### A.2. Tin tuyển dụng — Job Service, cổng 8083, schema job_db

| Use case | Method | Đường dẫn | Quyền | Mã lỗi nghiệp vụ chính |
|---|---|---|---|---|
| Khởi tạo tin tuyển dụng | POST | /api/v1/jobs | Đã xác thực và phải có doanh nghiệp, kiểm tra ở tầng service | ERR_IDEMPOTENT_REPLAY (409), ERR_RESOURCE_NOT_FOUND (404) |
| Duyệt tin tuyển dụng | POST | /api/v1/jobs/{id}/status | HR_ADMIN, kiểm tra ở tầng service | ERR_INVALID_STATE_TRANSITION (409) |
| Cập nhật trạng thái tin tuyển dụng | POST | /api/v1/jobs/{id}/status | RECRUITER gửi duyệt, HR_ADMIN, kiểm tra ở tầng service | ERR_INVALID_STATE_TRANSITION (409) |
| Cập nhật trạng thái tin tuyển dụng | GET | /api/v1/jobs/{id}/status-history | Đã xác thực, không kiểm tra doanh nghiệp hay quyền sở hữu, xem Phụ lục C ghi chú 2 | Không có |
| Xem danh sách tin tuyển dụng | GET | /api/v1/jobs | Công khai; HR_ADMIN và RECRUITER thấy theo doanh nghiệp | Không có |
| Xem danh sách tin tuyển dụng | GET | /api/v1/jobs/search | Công khai | Không có |
| Xem danh sách tin tuyển dụng | GET | /api/v1/jobs/{id} | Công khai; tin Nháp hoặc Chờ duyệt chỉ hiện với chủ doanh nghiệp | ERR_RESOURCE_NOT_FOUND (404) |
| Xem danh sách tin tuyển dụng | GET | /api/v1/employer/jobs | HR_ADMIN, RECRUITER, kiểm tra tường minh | 403 khi không thuộc doanh nghiệp |
| Xem danh sách tin tuyển dụng | GET | /api/v1/employer/jobs/{id} | HR_ADMIN, RECRUITER, kiểm tra tường minh | 403 khi không thuộc doanh nghiệp |

### A.3. Hồ sơ ứng viên trên quy trình tuyển dụng — ATS Service, cổng 8084, schema ats_db

| Use case | Method | Đường dẫn | Quyền | Mã lỗi nghiệp vụ chính |
|---|---|---|---|---|
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/employer/jobs/{jobId}/ats | RECRUITER, HR_ADMIN | ERR_TENANT_REQUIRED (403) |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/employer/jobs/{jobId}/ats/matches | RECRUITER, HR_ADMIN | ERR_JOB_NOT_FOUND (404) |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/employer/jobs/{jobId}/ats/stages/{stageId}/applications | RECRUITER, HR_ADMIN | ERR_STAGE_NOT_FOUND (404) |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/applications/{id} | Ứng viên sở hữu hoặc RECRUITER và HR_ADMIN cùng doanh nghiệp | ERR_TENANT_MISMATCH (403) |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/applications/{id}/cv | RECRUITER, HR_ADMIN cùng doanh nghiệp | ERR_CV_NOT_FOUND (404), ERR_CV_DOWNLOAD_FAILED (502) |
| Xem và xuất hồ sơ ứng viên | GET | /api/v1/applications/{id}/stage-history | Ứng viên sở hữu hoặc RECRUITER và HR_ADMIN cùng doanh nghiệp | ERR_TENANT_MISMATCH (403) |

### A.4. Tìm kiếm, xem chi tiết và ứng tuyển

| Use case | Service | Method | Đường dẫn | Quyền | Mã lỗi nghiệp vụ chính |
|---|---|---|---|---|---|
| Tìm kiếm và lọc việc làm | Job Service | GET | /api/v1/jobs/search | Công khai, API Gateway bỏ qua xác thực với GET /api/v1/jobs/ | Không có mã lỗi nghiệp vụ; lỗi tầng tìm kiếm được ghi log |
| Tìm kiếm và lọc việc làm | Job Service | GET | /api/v1/jobs | Công khai | Không có |
| Xem chi tiết tin tuyển dụng | Job Service | GET | /api/v1/jobs/{id} | Công khai; tin Nháp hoặc Chờ duyệt chỉ hiện với chủ doanh nghiệp | ERR_RESOURCE_NOT_FOUND (404), thông báo “Job not found or not published” |
| Xem chi tiết tin tuyển dụng | Company Service | GET | /api/v1/companies/tenant/{tenantId}/branding | Công khai | Không có, giao diện dự phòng bằng tên công ty trên tin |
| Ứng tuyển trực tiếp vào vị trí | Candidate Service | GET | /api/v1/candidate/cvs | Đã xác thực, theo ứng viên đang đăng nhập | Không có |
| Ứng tuyển trực tiếp vào vị trí | Candidate Service | POST | /api/v1/candidate/cv | Đã xác thực, theo ứng viên đang đăng nhập | ERR_FILE_TOO_LARGE (400), ERR_INVALID_FILE_TYPE (400), ERR_CV_LIMIT_EXCEEDED (400) |
| Ứng tuyển trực tiếp vào vị trí | ATS Service | POST | /api/v1/applications | CANDIDATE, kiểm tra ở tầng service; bắt buộc header Idempotency-Key | ERR_IDEMPOTENCY_KEY_REQUIRED (400), ERR_IDEMPOTENCY_KEY_INVALID (400), ERR_INVALID_RESOURCE_ID (400), ERR_JOB_NOT_PUBLISHED (422), ERR_CV_NOT_OWNED (403), ERR_DUPLICATE_APPLICATION (409) |
| Ứng tuyển trực tiếp vào vị trí | ATS Service | GET | /api/v1/candidate/applications | CANDIDATE, kiểm tra ở tầng service | Không có |
| Ứng tuyển trực tiếp vào vị trí | ATS Service | POST | /api/v1/applications/{id}/withdraw | CANDIDATE, kiểm tra ở tầng service | ERR_APPLICATION_NOT_FOUND (404), ERR_APPLICATION_NOT_OWNED (403), ERR_TERMINAL_APPLICATION (409) |
| Ứng tuyển trực tiếp vào vị trí | Job Service | GET | /api/v1/internal/jobs/{id}/status | Khoá nội bộ, dùng trong luồng nộp hồ sơ | Không có |
| Ứng tuyển trực tiếp vào vị trí | Candidate Service | GET | /api/v1/internal/cvs/{cvId} | Khoá nội bộ, dùng trong luồng nộp hồ sơ để kiểm tra quyền sở hữu CV | Không có |
| Ứng tuyển trực tiếp vào vị trí | IAM Service | GET | /api/v1/internal/tenants/{tenantId}/recruiters | Khoá nội bộ, dùng để xác định người nhận thông báo | Không có |

---

_Phụ lục A. Bảng đối chiếu use case với API hiện thực_

## Phụ lục B. Ma trận chuyển trạng thái tin tuyển dụng

Nguồn: com.rms.job.entity.JobStatus và JobServiceImpl.changeStatus.

| Từ \ Đến | Nháp (DRAFT) | Chờ duyệt (PENDING_APPROVAL) | Đã đăng (PUBLISHED) | Đã đóng (CLOSED) |
|---|---|---|---|---|
| Nháp (DRAFT) | Không áp dụng | Nhà tuyển dụng gửi duyệt | Quản trị nhân sự đăng trực tiếp | Không hợp lệ |
| Chờ duyệt (PENDING_APPROVAL) | Quản trị nhân sự từ chối, bắt buộc có lý do | Không áp dụng | Quản trị nhân sự duyệt | Không hợp lệ |
| Đã đăng (PUBLISHED) | Không hợp lệ | Không hợp lệ | Không áp dụng | Quản trị nhân sự dừng tuyển hoặc hệ thống tự đóng khi hết hạn |
| Đã đóng (CLOSED) | Không hợp lệ | Không hợp lệ | Không hợp lệ | Không áp dụng |

### B.1. Ma trận quyền theo thao tác

| Thao tác | Nhà tuyển dụng (RECRUITER) | Quản trị nhân sự (HR_ADMIN) | Ứng viên (CANDIDATE) | Quản trị viên hệ thống (SYS_ADMIN) |
|---|---|---|---|---|
| Khởi tạo tin tuyển dụng | Được, cần thuộc doanh nghiệp | Được, cần thuộc doanh nghiệp | Không | Không |
| Sửa tin tuyển dụng | Được, trừ trạng thái Chờ duyệt và Đã đóng | Được, trừ trạng thái Chờ duyệt và Đã đóng | Không | Không |
| Xoá tin tuyển dụng | Được, chỉ bản nháp | Được, chỉ bản nháp | Không | Không |
| Gửi duyệt, Nháp sang Chờ duyệt | Được | Được | Không | Không |
| Duyệt hoặc từ chối, Chờ duyệt sang Đã đăng hoặc Nháp | Không | Được | Không | Không |
| Đăng trực tiếp, Nháp sang Đã đăng | Không | Được | Không | Không |
| Dừng tuyển, Đã đăng sang Đã đóng | Không | Được | Không | Không |
| Xem danh sách tin tuyển dụng của doanh nghiệp | Được | Được | Không | Không |
| Xem bảng quy trình ATS và CV ứng viên | Được | Được | Không | Không |
| Xem và xuất hồ sơ của chính mình | Không | Không | Được | Không |
| Ứng tuyển trực tiếp vào vị trí | Không | Không | Được | Không |
| Tìm kiếm và lọc việc làm | Được | Được | Được | Không, hệ thống chuyển hướng sang màn hình quản lý doanh nghiệp |
| Xem chi tiết tin tuyển dụng công khai | Được | Được | Được | Không, hệ thống chuyển hướng sang màn hình quản lý doanh nghiệp |
| Xem chi tiết tin tuyển dụng của doanh nghiệp ở mọi trạng thái | Được | Được | Không | Không |
| Tải lên CV trong hộp thoại ứng tuyển | Không | Không | Được | Không |
| Rút hồ sơ ứng tuyển đang xử lý | Không | Không | Được | Không |

---

## Phụ lục C. Ghi chú ánh xạ mã yêu cầu

Các mã yêu cầu trong bảng đặc tả được lấy từ Bảng 2.1 (yêu cầu chức năng) và Bảng 2.2 (yêu cầu phi chức năng) của Báo cáo Đồ án Quản lý tuyển dụng. Ba khoảng trống cần được nhóm biên tập xử lý:

| Khoảng trống | Hiện trạng | Đề xuất |
|---|---|---|
| Cập nhật hồ sơ cá nhân chưa có mã riêng | Đang dùng AUTH-02 mô tả hành vi xem, không mô tả hành vi cập nhật | Bổ sung mã mới trong nhóm AUTH, ví dụ AUTH-07 Cập nhật thông tin cá nhân, và trong nhóm CAN, ví dụ CAN-07 Cập nhật hồ sơ ứng viên |
| Xuất dữ liệu cá nhân chưa được mô tả rõ trong UTIL-02 | UTIL-02 Báo cáo, Thống kê được định nghĩa cho thống kê hồ sơ, chưa nói tới xuất dữ liệu cá nhân theo quyền truy cập của chủ thể dữ liệu | Bổ sung mã riêng, ví dụ UTIL-04 Xuất dữ liệu cá nhân, và ghi rõ định dạng đầu ra JSON |
| Quản lý CV chưa có mã riêng | Đang dùng UTIL-01 Upload tài liệu và NFR-08 An toàn dữ liệu | Bổ sung mã trong nhóm CAN mô tả đầy đủ thao tác thêm, xoá, đặt mặc định và tải CV |

Các điểm sau đây đã được phản ánh trong mã nguồn và nên được đưa vào phần Phân tích và thiết kế hoặc Hạn chế của hệ thống:

| STT | Nội dung | Vị trí trong mã nguồn |
|---|---|---|
| 1 | Các điểm cuối ghi trong Job Service chưa có kiểm tra vai trò ở tầng Controller. POST, PUT và DELETE trên /api/v1/jobs chỉ yêu cầu đã xác thực; kiểm tra vai trò RECRUITER và HR_ADMIN chỉ được thực hiện rời rạc trong changeStatus. Khi tài khoản không có header tenant, hàm lấy tin tuyển dụng theo doanh nghiệp rơi về truy vấn không giới hạn. | JobController, JobServiceImpl.getJobForTenantOrThrow |
| 2 | GET /api/v1/jobs/{id}/status-history không kiểm tra doanh nghiệp hay quyền sở hữu. Hàm này không nhận tham số tenant hay vai trò nên mọi tài khoản đã đăng nhập đều đọc được lịch sử trạng thái của bất kỳ tin tuyển dụng nào, kể cả tin thuộc doanh nghiệp khác và tin ở trạng thái Nháp hoặc Chờ duyệt. | JobController.statusHistory, JobServiceImpl.getStatusHistory |
| 3 | Bộ nhớ đệm khoá idempotency của Job Service nằm trong RAM tiến trình, không dùng chung giữa các bản sao và mất khi khởi động lại. Khoá được ghép từ tenant và mã người dùng nên các yêu cầu không kèm hai header này sẽ dùng chung khoá global và anon. | IdempotencyInterceptor |
| 4 | Khoá nội bộ mặc định có giá trị dự đoán được và các endpoint nội bộ được cấu hình permitAll ở tầng Spring Security, hoàn toàn dựa vào khoá dùng chung này. Các header định danh người dùng, tenant và vai trò do Gateway chèn vào cũng được dịch vụ con tin làm chưa kiểm chứng nên khoá nội bộ chính là ranh giới tin cậy duy nhất. | InternalSecretFilter, InternalHeaderAuthFilter, SecurityConfig |
| 5 | Việc phát sự kiện tin tuyển dụng không có cơ chế outbox hay thử lại bền vững nên trạng thái CSDL và sự kiện đã phát có thể lệch nhau khi RabbitMQ không sẵn sàng. | JobEventPublisher |
| 6 | Nhật ký ứng viên và mã ứng viên dùng hai hệ khoá khác nhau, mã số nguyên và UUID. Mã ứng viên được chuyển đổi bằng cách đưa mã số nguyên vào phần bit thấp của một UUID khi trao đổi với ATS Service. | Candidate, ApplicationService.submit |
| 7 | Kiểm tra CV đang được dùng chỉ tính các hồ sơ ở trạng thái ACTIVE nên một hồ sơ đã tuyển vẫn tham chiếu tới CV đó mà không bị tính là đang sử dụng. | ApplicationService.isCvInUse |
| 8 | Hộp thoại ứng tuyển nhận tệp theo danh sách mở rộng .pdf, .doc, .docx và thông báo lỗi cũng ghi hỗ trợ ba định dạng, nhưng Candidate Service chỉ chấp nhận tệp có chữ ký %PDF. Người dùng tải lên tệp DOC hoặc DOCX sẽ nhận lỗi “Invalid file format: only valid PDF files are permitted”. | ApplyModal, CandidateServiceImpl.uploadCvInternal |
| 9 | Hộp thoại ứng tuyển đọc mã CV của tệp vừa tải lên từ trường id của phản hồi tải lên, trong khi Candidate Service trả về đối tượng CV đầy đủ ở tầng ngoài. Nếu trường này không có, CV mới vẫn được lưu vào hồ sơ và tự chọn trong danh sách nhưng mã CV giữ nguyên lựa chọn trước đó, nên cần kiểm thử lại luồng tải CV ngay trong hộp thoại ứng tuyển. | ApplyModal.handleFileUpload, CandidateController.uploadCv |
| 10 | Bộ lọc kỹ năng trên giao diện gửi một chuỗi duy nhất và chỉ hỗ trợ khớp chính xác một giá trị, trong khi dịch vụ tìm kiếm đã hỗ trợ lọc đồng thời nhiều kỹ năng qua danh sách. Bộ lọc địa điểm cũng khớp chính xác toàn chuỗi, không tìm theo chuỗi con. | JobSearchPage, JobSearchRepositoryImpl, JobSearchRequest |
| 11 | Trong luồng rút hồ sơ ứng tuyển, hàm gửi thông báo truyền thẳng mã tin tuyển dụng dạng UUID vào hàm nhận mã số nguyên, và phần thông báo nhận nhầm giá trị doanh nghiệp của hồ sơ làm mã người tạo tin. Hệ quả là có thể tra cứu sai tin tuyển dụng và thông báo không tới đúng người phụ trách. | ApplicationService.withdraw, InternalServiceClient.getJobStatus |
