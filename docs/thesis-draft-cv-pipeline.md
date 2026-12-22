# Bản nháp nội dung luận văn: đầu vào là CV ứng viên

> Ghi chú cho tác giả (xoá trước khi đưa vào luận văn):
> - Văn bản dưới đây khớp với mã nguồn ở parser phiên bản 3 (`services/ai-matching/cv_parser.py`) và kết quả
>   chạy `services/ai-matching/eval/eval_seed.py` ngày 16/12/2026.
> - [CẦN XÁC NHẬN]: bộ nhãn `seed_labels.json` hiện là bản nháp. Sau khi rà soát, nếu nhãn thay đổi thì chạy lại
>   `eval_seed.py` và cập nhật Bảng 2.y và 2.z.
> - Số bảng/hình (2.x, 2.y, …) cần đánh lại cho khớp với luận văn.

---

## 2.3.1 Chuẩn bị dữ liệu đầu vào

### a) Đầu vào phía ứng viên: CV đã nộp

Đầu vào của mô hình phía ứng viên là **tệp CV (PDF) mà ứng viên đã nộp**, không phải các trường hồ sơ
nhập trên hệ thống:

- Trong chức năng **xếp hạng ATS**, mỗi hồ sơ ứng tuyển được chấm theo đúng CV đính kèm khi ứng tuyển.
- Trong chức năng **gợi ý việc làm**, hệ thống dùng **CV mặc định** của ứng viên. Khi ứng viên đổi CV mặc định,
  danh sách gợi ý thay đổi theo.

Cách làm này phản ánh đúng thực tế tuyển dụng: nhà tuyển dụng đánh giá trên CV được gửi, và một ứng viên có
thể chuẩn bị nhiều CV cho các vị trí khác nhau.

Khó khăn chính là giới hạn đầu vào của mô hình. Bi-encoder chỉ đọc **128 token đầu tiên** (126 token nội dung
sau khi trừ [CLS] và [SEP]); phần còn lại bị cắt bỏ và không ảnh hưởng đến điểm. Trong khi đó, thứ tự tự nhiên
của một CV thường là họ tên, thông tin liên hệ, mục tiêu nghề nghiệp, kinh nghiệm, dự án, học vấn, và **kỹ năng
nằm gần cuối**. Nếu đưa nguyên văn bản PDF vào mô hình, phần cửa sổ 128 token chủ yếu chứa thông tin liên hệ
và mô tả chung, còn những tín hiệu quan trọng nhất (chức danh, kỹ năng) có thể bị cắt mất. Vì vậy CV phải được
phân tích, làm sạch và **sắp xếp lại** trước khi đưa vào mô hình.

### b) Quy trình xử lý CV

CV được xử lý **một lần khi tải lên**, tại dịch vụ AI (Python, thư viện PyMuPDF). Kết quả được lưu kèm CV
trong cơ sở dữ liệu. Quy trình gồm sáu bước (Hình 2.x):

1. **Trích xuất văn bản theo bố cục.** Đọc tối đa 5 trang đầu. Mỗi dòng văn bản được lấy kèm toạ độ, cỡ chữ và
   độ đậm. Với CV hai cột hoặc có thanh bên, hệ thống phát hiện đường chia cột theo toạ độ ngang và đọc từng
   cột từ trên xuống. Các dòng bị ngắt do xuống dòng tự động được nối lại.

2. **Kiểm tra chất lượng.** CV bị từ chối ngay khi tải lên (thông báo "Không đọc được nội dung CV…") nếu rơi
   vào một trong các trường hợp:
   - ít hơn 300 ký tự (CV dạng ảnh chụp hoặc bản scan không có lớp văn bản);
   - tỉ lệ chữ cái dưới 60%;
   - quá 2% ký tự không ánh xạ được sang Unicode;
   - văn bản mang dấu hiệu của bảng mã tiếng Việt cũ (TCVN3, VNI), vốn trích xuất ra thành ký tự rác.

   Hệ thống không thực hiện OCR. Từ chối ngay khi tải lên giúp ứng viên biết để nộp lại CV khác, thay vì bị
   chấm điểm sai một cách âm thầm.

3. **Nhận diện tiêu đề mục.** Một dòng ngắn (không quá 6 từ) được coi là tiêu đề mục nếu, sau khi bỏ dấu và
   chuyển về chữ thường, nó khớp với từ điển song ngữ Việt–Anh. Ví dụ:
   - "Kinh nghiệm làm việc" / "Work experience" → kinh nghiệm;
   - "Kỹ năng" / "Skills" → kỹ năng;
   - "Học vấn" / "Education" → học vấn.

   Một số mục bị loại bỏ vì không mang thông tin về năng lực: thông tin cá nhân, liên hệ, người tham chiếu, sở
   thích, hoạt động ngoại khoá.

4. **Làm sạch.** Loại bỏ:
   - họ tên ứng viên;
   - email, số điện thoại, đường dẫn;
   - các khoảng thời gian ("01/2021 – nay", "Jan 2021 – Present"). Chúng tốn token mà không giúp so khớp
     ngữ nghĩa.

   Các khoảng thời gian không bị bỏ đi mà được giữ riêng để tính số năm kinh nghiệm (bước 6).

5. **Tái cấu trúc theo thứ tự ưu tiên.** Nội dung được chia thành các mục và sắp xếp lại theo Bảng 2.x. Chỉ
   năm mục đầu được đưa vào mô hình để chấm điểm. Các mục còn lại vẫn được lưu và dùng cho bước kiểm tra kỹ
   năng theo luật (mục 2.3.4). Lựa chọn này được kiểm chứng bằng thực nghiệm ở mục 2.4.x.

6. **Tính số năm kinh nghiệm.** Dùng các khoảng thời gian tìm thấy trong mục kinh nghiệm. Các khoảng chồng
   lấn được gộp lại. Khoảng đang diễn ra ("hiện tại", "Present") được tính đến ngày truy vấn, nên số năm
   kinh nghiệm được tính lúc sử dụng chứ không cố định lúc tải lên.

**Bảng 2.x. Thứ tự các mục trong văn bản CV đưa vào mô hình**

| Thứ tự | Mục | Nội dung | Được mô hình chấm |
|---|---|---|---|
| 1 | Chức danh trong CV | Chức danh ở phần đầu CV (sau khi bỏ họ tên, liên hệ) | Có |
| 2 | Kỹ năng | Tối đa 8 kỹ năng đầu tiên của mục kỹ năng, đã bỏ nhãn nhóm | Có |
| 3 | Vị trí đã làm | "Chức danh – Công ty" của từng kinh nghiệm | Có |
| 4 | Học vấn | Bằng cấp/chuyên ngành (không gồm tên trường) | Có |
| 5 | Mục tiêu / Giới thiệu | Mục tiêu nghề nghiệp, phần giới thiệu | Có |
| 6–12 | Mô tả kinh nghiệm, dự án, mô tả học vấn (gồm tên trường), kỹ năng còn lại, chứng chỉ, ngoại ngữ, nội dung khác | Phần còn lại của CV | Không (chỉ dùng cho kiểm tra kỹ năng) |

Nếu CV không có tiêu đề mục nào nhận diện được, toàn bộ nội dung (đã làm sạch) được gộp thành một mục duy nhất
"Nội dung CV". Mục này được chấm điểm và đứng sau chức danh.

Văn bản đưa vào mô hình là các mục được chấm, nối với nhau bằng dấu ". ". Trong mọi trường hợp, phần chức
danh, kỹ năng và vị trí đã làm của các CV thử nghiệm đều nằm trọn trong cửa sổ 126 token (Bảng 2.y, cột
"Mục chính trong cửa sổ").

### c) Lưu trữ và phiên bản bộ phân tích

Kết quả phân tích được lưu cùng CV và gắn với số phiên bản của bộ phân tích:
- các mục văn bản;
- danh sách kỹ năng;
- các khoảng thời gian kinh nghiệm.

Khi bộ phân tích được cải tiến, số phiên bản tăng lên. CV nào được phân tích bởi phiên bản cũ sẽ được phân tích
lại ở lần sử dụng kế tiếp, không cần chạy di chuyển dữ liệu riêng.

### d) Đầu vào phía tin tuyển dụng

[Giữ nguyên nội dung hiện có về văn bản tin tuyển dụng: tiêu đề, kỹ năng yêu cầu, yêu cầu, mô tả.]

---

## Điều chỉnh mục 2.3.3 (gợi ý việc làm), bước 1

> **Bước 1. Lấy văn bản ứng viên.** Hệ thống lấy CV mặc định của ứng viên, dùng kết quả phân tích đã lưu (mục
> 2.3.1). Nếu ứng viên chưa có CV, hoặc CV mặc định không đọc được, danh sách gợi ý để trống và giao diện nhắc
> ứng viên tải CV lên.

## Điều chỉnh mục 2.3.4 (giải thích kết quả)

> - Giải thích theo phương pháp bỏ-từng-phần (leave-one-out) chỉ chạy trên các mục mà mô hình chấm (năm mục
>   đầu của Bảng 2.x). Vì vậy tổng điểm trong phần giải thích luôn bằng điểm hiển thị ở danh sách xếp hạng và
>   gợi ý.
> - Kiểm tra kỹ năng theo luật tìm kỹ năng yêu cầu của tin tuyển dụng trong **toàn bộ** CV, kể cả các mục mô
>   hình không chấm như mô tả kinh nghiệm và dự án. Việc so khớp theo từ hoặc cụm 1–3 từ nguyên vẹn, không phân
>   biệt hoa thường và dấu câu. Nhờ vậy "Spring Boot" khớp với "SpringBoot", còn "Java" không khớp với
>   "JavaScript". Kỹ năng không quá 2 ký tự (như "C", "R") phải khớp chính xác cả chữ hoa/thường.

---

## 2.4.x Đánh giá trên định dạng đầu vào của hệ thống

### a) Mục tiêu

Các kết quả ở mục 2.4 [các mục trước] đo trên tập dữ liệu kiểm định của quá trình huấn luyện, có định dạng
"Role: … Skills: … Experience: …". Trong hệ thống, đầu vào thực tế là CV PDF sau khi qua quy trình ở mục 2.3.1.
Thực nghiệm này trả lời hai câu hỏi:

1. Chất lượng xếp hạng có được giữ khi đầu vào là CV thay vì văn bản hồ sơ có cấu trúc không?
2. Các lựa chọn trong quy trình xử lý CV (thứ tự mục, giới hạn số kỹ năng, chỉ chấm các mục chính) có cải
   thiện kết quả không?

### b) Dữ liệu và nhãn

- **CV:** 21 CV PDF của 19 ứng viên trong dữ liệu mẫu của hệ thống, trong đó một ứng viên có 3 phiên bản CV.
  Các CV trải rộng các nhóm nghề: backend Java/Kotlin/Node.js, frontend React/Vue, mobile, QA, dữ liệu, thiết
  kế, phân tích nghiệp vụ, kinh doanh.
- **Tin tuyển dụng:** 25 tin đang đăng tuyển. Tin đã hết hạn không được đưa vào.
- **Nhãn:** mỗi cặp CV–tin (525 cặp) được gán mức liên quan 0–3 theo nhóm nghề và cấp bậc:
  - cùng nhóm nghề, cùng cấp bậc: 3;
  - cùng nhóm nghề, khác cấp bậc: 2;
  - nhóm nghề lân cận: 1 hoặc 2, ví dụ Java–Kotlin là 2, React–Vue là 1;
  - còn lại: 0.

  Một cặp được coi là phù hợp khi nhãn ≥ 2. [CẦN XÁC NHẬN: nhãn do tác giả gán và đã được rà soát.]

### c) Các phương án so sánh

| Ký hiệu | Văn bản ứng viên đưa vào mô hình |
|---|---|
| P | Văn bản hồ sơ có cấu trúc (cách làm trước đây, đối chứng) |
| R | Văn bản thô trích xuất từ PDF, giữ nguyên thứ tự |
| C | CV sau quy trình 2.3.1, chỉ năm mục được chấm (phương án được chọn) |
| C-full | Như C nhưng đưa tất cả các mục vào mô hình |
| C+L | Như C, thêm tiền tố trường theo định dạng huấn luyện ("Role:", "Skills:") |
| C-s6, C-s12, C-sall | Như C với giới hạn 6, 12 kỹ năng, hoặc không giới hạn |

### d) Độ đo

- **Gợi ý việc làm** (với mỗi CV, xếp hạng 25 tin):
  - NDCG@10;
  - Precision@5 và MRR (phù hợp = nhãn ≥ 2);
  - tỉ lệ "rò rỉ": trong các tin được hiển thị (mức ≥ 1, "Phù hợp thấp" trở lên), tỉ lệ tin có nhãn 0.
- **Xếp hạng ATS** (với mỗi tin, xếp hạng 21 CV): hệ số tương quan hạng Spearman giữa điểm mô hình và nhãn,
  lấy trung bình trên các tin.
- **Độ phủ cửa sổ:** tỉ lệ CV có phần chức danh, kỹ năng và vị trí đã làm nằm trọn trong 126 token.

### e) Kết quả

**Bảng 2.y. Kết quả trên 21 CV × 25 tin tuyển dụng**

| Phương án | NDCG@10 | P@5 | MRR | Rò rỉ | Số tin hiển thị TB | Spearman | Mục chính trong cửa sổ |
|---|---|---|---|---|---|---|---|
| P (đối chứng) | 0,935 | 0,429 | 1,000 | 17,4% | 4,4 | 0,621 | – |
| R | 0,915 | 0,429 | 1,000 | 40,0% | 7,0 | 0,609 | – |
| **C** | **0,930** | **0,438** | **1,000** | 29,4% | 6,0 | 0,618 | 100% |
| C-full | 0,927 | 0,429 | 1,000 | 36,4% | 6,8 | 0,617 | 100% |
| C+L | 0,914 | 0,429 | 0,976 | 30,5% | 5,8 | 0,612 | 100% |
| C-s6 | 0,923 | 0,419 | 0,976 | 24,7% | 5,4 | 0,613 | 100% |
| C-s12 | 0,904 | 0,419 | 0,976 | 32,8% | 6,2 | 0,611 | 100% |
| C-sall | 0,905 | 0,419 | 0,976 | 32,2% | 6,3 | 0,613 | 100% |

**Bảng 2.z. Ảnh hưởng của từng cải tiến trong quy trình xử lý CV (phương án C)**

| Phiên bản | Thay đổi | NDCG@10 | Rò rỉ |
|---|---|---|---|
| 1 | Tất cả các mục, không giới hạn kỹ năng, học vấn gồm tên trường | 0,895 | 37,9% |
| 2 | + giới hạn 8 kỹ năng, học vấn chỉ giữ bằng cấp | 0,927 | 36,4% |
| 3 | + chỉ chấm năm mục chính | 0,930 | 29,4% |

### f) Nhận xét

1. **Văn bản thô (R) kém nhất về rò rỉ.** Đưa nguyên văn bản PDF vào mô hình cho tỉ lệ rò rỉ cao nhất (40%):
   thông tin liên hệ và mô tả chung chiếm phần lớn cửa sổ 128 token. Điều này xác nhận sự cần thiết của bước
   phân tích và sắp xếp lại.
2. **Chất lượng xếp hạng của C tương đương đối chứng P.** Chênh lệch NDCG@10 là 0,005 và Spearman là 0,003,
   nằm trong mức dao động của một tập 21 CV. P@5 của C cao hơn P. Như vậy chuyển đầu vào từ hồ sơ sang CV không
   làm giảm khả năng xếp hạng.
3. **Mỗi cải tiến đều có tác dụng (Bảng 2.z).**
   - Giới hạn số kỹ năng và bỏ tên trường giúp chức danh và vị trí đã làm không bị đẩy ra khỏi cửa sổ token.
   - Chỉ chấm các mục chính giảm rò rỉ thêm 7 điểm phần trăm: phần mô tả chung chung ("làm việc nhóm, giao
     tiếp tốt…") làm tăng độ tương đồng với nhiều tin không liên quan.
4. **Tiền tố trường (C+L) không giúp ích**, dù gần với định dạng huấn luyện hơn. Nguyên nhân có thể là văn bản
   tin tuyển dụng trong hệ thống không có tiền tố tương ứng.
5. **Giới hạn 6 kỹ năng (C-s6) rò rỉ ít hơn nhưng xếp hạng kém hơn**, vì bỏ đi cả những kỹ năng thực sự quan
   trọng. Giới hạn 8 được chọn để cân bằng.
6. **Rò rỉ vẫn cao hơn đối chứng (29,4% so với 17,4%).** CV chứa nhiều thông tin hơn văn bản hồ sơ ngắn gọn nên
   điểm tương đồng chung cao hơn. Trong khi đó, các ngưỡng phân mức (0,6327 / 0,7639 / 0,8506) được hiệu chỉnh
   trên định dạng dữ liệu huấn luyện. Hiệu chỉnh lại ngưỡng trên dữ liệu CV thực là hướng cải thiện (mục hạn
   chế).

---

## Bổ sung vào phần Hạn chế

- **CV dạng ảnh/scan không được hỗ trợ.** Hệ thống không có OCR nên từ chối các CV này khi tải lên, cùng với
  CV dùng bảng mã tiếng Việt cũ (TCVN3, VNI).
- **Bộ phân tích dựa trên luật.** Nó nhận diện tiêu đề mục bằng từ điển song ngữ; tiêu đề lạ (ví dụ "Hành
  trình sự nghiệp") sẽ không được nhận ra và nội dung rơi vào mục "Nội dung khác" hoặc "Nội dung CV". Bố cục
  phức tạp (bảng, nhiều hơn hai cột, chữ trong hình) có thể bị đọc sai thứ tự. Chỉ 5 trang đầu được đọc.
- **Mô hình chỉ đọc 128 token.** Phần lớn nội dung CV không tham gia vào điểm. Hệ thống giảm thiểu bằng cách
  đưa thông tin quan trọng lên đầu, nhưng mô tả kinh nghiệm chi tiết chỉ được dùng trong kiểm tra kỹ năng theo
  luật.
- **Ngưỡng phân mức hiệu chỉnh trên dữ liệu huấn luyện.** Trên CV, điểm có xu hướng cao hơn nên một số tin ít
  liên quan vẫn được hiển thị ở mức "Phù hợp thấp" (tỉ lệ rò rỉ 29,4% trong thực nghiệm 2.4.x).
- **Thực nghiệm 2.4.x có quy mô nhỏ.**
  - Chỉ có 21 CV.
  - Các CV mẫu được sinh từ dữ liệu hồ sơ theo một mẫu trình bày tiếng Anh thống nhất.
  - CV tiếng Việt chỉ được kiểm tra định tính trên 3 CV mẫu (một cột, hai cột, không có tiêu đề mục).
  - Nhãn do tác giả gán theo nhóm nghề.

  Kết quả cần được kiểm chứng trên CV thực tế đa dạng hơn.
- **Một số nhầm lẫn còn tồn tại.** Mô hình còn nhầm giữa các vai trò có kỹ năng chồng lấn. Ví dụ, CV backend
  Node.js đạt 54% với tin Frontend React; CV Product Owner được xếp tin kinh doanh B2B cao hơn tin Product
  Manager.
