# Kịch bản biểu đồ tuần tự

Mỗi bước trong kịch bản tương ứng đúng với một thông điệp có cùng số thứ tự trong biểu đồ `.puml` cùng thư mục.

## 1. Khởi tạo tin tuyển dụng

Biểu đồ: `01-khoi-tao-tin-tuyen-dung.puml`

Kịch bản:
1. Nhà tuyển dụng thực hiện hành động "Chọn Quản lý tin tuyển dụng".
2. Lớp EmployerJobListPage.jsx gọi lớp gateway.
3. Lớp gateway thực hiện định tuyến.
4. Lớp gateway gọi lớp EmployerJobController.
5. Lớp EmployerJobController thực hiện hàm listForTenant().
6. Lớp EmployerJobController gọi lớp JobServiceImpl.
7. Lớp JobServiceImpl thực hiện hàm listJobs().
8. Lớp JobServiceImpl gọi lớp JobRepository.
9. Lớp JobRepository thực hiện hàm findByTenantId().
10. Lớp JobRepository gọi lớp Job.
11. Lớp Job thực hiện khởi tạo đối tượng.
12. Lớp Job trả về kết quả cho lớp JobRepository.
13. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
14. Lớp JobServiceImpl trả về kết quả cho lớp EmployerJobController.
15. Lớp EmployerJobController trả về kết quả cho lớp gateway.
16. Lớp gateway trả về kết quả cho lớp EmployerJobListPage.jsx.
17. Lớp EmployerJobListPage.jsx hiển thị giao diện danh sách tin tuyển dụng của doanh nghiệp (Tiêu đề, Địa điểm, Trạng thái, Thao tác) cho nhà tuyển dụng.
18. Nhà tuyển dụng thực hiện hành động "Chọn Tạo tin mới".
19. Lớp EmployerJobListPage.jsx gọi lớp JobFormPage.jsx.
20. Lớp JobFormPage.jsx hiển thị giao diện form "Tạo tin tuyển dụng mới" cho nhà tuyển dụng.
21. Nhà tuyển dụng điền đầy đủ thông tin và bấm "Tạo tin (Nháp)".
22. Lớp JobFormPage.jsx gọi lớp gateway.
23. Lớp gateway thực hiện định tuyến.
24. Lớp gateway gọi lớp JobController.
25. Lớp JobController thực hiện hàm create().
26. Lớp JobController gọi lớp JobServiceImpl.
27. Lớp JobServiceImpl thực hiện hàm createJob().
28. Lớp JobServiceImpl gọi lớp InternalCompanyController.
29. Lớp InternalCompanyController thực hiện hàm getCompanyByTenant().
30. Lớp InternalCompanyController gọi lớp CompanyServiceImpl.
31. Lớp CompanyServiceImpl thực hiện hàm getInternalCompanyByTenant().
32. Lớp CompanyServiceImpl gọi lớp InternalTenantController.
33. Lớp InternalTenantController thực hiện hàm getName().
34. Lớp InternalTenantController gọi lớp TenantService.
35. Lớp TenantService thực hiện hàm getTenant().
36. Lớp TenantService gọi lớp TenantRepository.
37. Lớp TenantRepository thực hiện hàm findById().
38. Lớp TenantRepository gọi lớp Tenant.
39. Lớp Tenant thực hiện khởi tạo đối tượng.
40. Lớp Tenant trả về kết quả cho lớp TenantRepository.
41. Lớp TenantRepository trả về kết quả cho lớp TenantService.
42. Lớp TenantService trả về kết quả cho lớp InternalTenantController.
43. Lớp InternalTenantController trả về kết quả cho lớp CompanyServiceImpl.
44. Lớp CompanyServiceImpl gọi lớp CompanyRepository.
45. Lớp CompanyRepository thực hiện hàm findByTenantId().
46. Lớp CompanyRepository gọi lớp Company.
47. Lớp Company thực hiện khởi tạo đối tượng.
48. Lớp Company trả về kết quả cho lớp CompanyRepository.
49. Lớp CompanyRepository trả về kết quả cho lớp CompanyServiceImpl.
50. Lớp CompanyServiceImpl gọi lớp CompanyRepository.
51. Lớp CompanyRepository thực hiện hàm findById().
52. Lớp CompanyRepository gọi lớp Company.
53. Lớp Company thực hiện khởi tạo đối tượng.
54. Lớp Company trả về kết quả cho lớp CompanyRepository.
55. Lớp CompanyRepository trả về kết quả cho lớp CompanyServiceImpl.
56. Lớp CompanyServiceImpl trả về kết quả cho lớp InternalCompanyController.
57. Lớp InternalCompanyController trả về kết quả cho lớp JobServiceImpl.
58. Lớp JobServiceImpl gọi lớp JobRepository.
59. Lớp JobRepository thực hiện hàm save().
60. Lớp JobRepository gọi lớp Job.
61. Lớp Job thực hiện khởi tạo đối tượng (trạng thái DRAFT).
62. Lớp Job trả về kết quả cho lớp JobRepository.
63. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
64. Lớp JobServiceImpl gọi lớp JobSearchRepository.
65. Lớp JobSearchRepository thực hiện hàm deleteById() (tin Nháp không được đưa vào chỉ mục tìm kiếm).
66. Lớp JobSearchRepository trả về kết quả cho lớp JobServiceImpl.
67. Lớp JobServiceImpl gọi lớp JobStatusHistoryRepository.
68. Lớp JobStatusHistoryRepository thực hiện hàm save().
69. Lớp JobStatusHistoryRepository gọi lớp JobStatusHistory.
70. Lớp JobStatusHistory thực hiện khởi tạo đối tượng.
71. Lớp JobStatusHistory trả về kết quả cho lớp JobStatusHistoryRepository.
72. Lớp JobStatusHistoryRepository trả về kết quả cho lớp JobServiceImpl.
73. Lớp JobServiceImpl gọi lớp InternalApplicationController.
74. Lớp InternalApplicationController thực hiện hàm createDefaultStages().
75. Lớp InternalApplicationController gọi lớp ApplicationService.
76. Lớp ApplicationService thực hiện hàm createDefaultStagesForJob().
77. Lớp ApplicationService gọi lớp PipelineStageRepository.
78. Lớp PipelineStageRepository thực hiện hàm findFirstByJobIdAndTenantIdOrderBySequenceOrder().
79. Lớp PipelineStageRepository trả về kết quả cho lớp ApplicationService (tin mới chưa có giai đoạn nào).
80. Lớp ApplicationService gọi lớp PipelineStageRepository.
81. Lớp PipelineStageRepository thực hiện hàm saveAll().
82. Lớp PipelineStageRepository gọi lớp PipelineStage.
83. Lớp PipelineStage thực hiện khởi tạo đối tượng (6 giai đoạn mặc định: New, Screening, Interviewing, Offered, Hired, Rejected).
84. Lớp PipelineStage trả về kết quả cho lớp PipelineStageRepository.
85. Lớp PipelineStageRepository trả về kết quả cho lớp ApplicationService.
86. Lớp ApplicationService trả về kết quả cho lớp InternalApplicationController.
87. Lớp InternalApplicationController trả về kết quả cho lớp JobServiceImpl.
88. Lớp JobServiceImpl gọi lớp JobEventPublisher.
89. Lớp JobEventPublisher thực hiện hàm publishJobCreated() (gửi sự kiện job.created lên RabbitMQ).
90. Lớp JobServiceImpl trả về kết quả cho lớp JobController.
91. Lớp JobController trả về kết quả cho lớp gateway.
92. Lớp gateway trả về kết quả cho lớp JobFormPage.jsx.
93. Lớp JobFormPage.jsx gọi lớp EmployerJobListPage.jsx.
94. Lớp EmployerJobListPage.jsx tải lại danh sách (lặp lại các bước 2–16) và hiển thị giao diện cho nhà tuyển dụng, trong đó tin mới ở trạng thái "Nháp".

Ngoại lệ:
- 21a. Nhà tuyển dụng bỏ trống trường bắt buộc (Tiêu đề, Mô tả công việc, Địa điểm) và bấm "Tạo tin (Nháp)" → Lớp JobFormPage.jsx kiểm tra trường bắt buộc và hiển thị thông báo lỗi bỏ trống thông tin; không gửi yêu cầu tới gateway, form tạo tin vẫn được giữ nguyên.

## 2. Gửi duyệt và phê duyệt tin tuyển dụng

Biểu đồ: `02-duyet-va-phe-duyet-tin-tuyen-dung.puml`

Kịch bản:
1. Nhà tuyển dụng thực hiện hành động "Chọn Quản lý tin tuyển dụng".
2. Lớp EmployerJobListPage.jsx gọi lớp gateway.
3. Lớp gateway thực hiện định tuyến.
4. Lớp gateway gọi lớp EmployerJobController.
5. Lớp EmployerJobController thực hiện hàm listForTenant().
6. Lớp EmployerJobController gọi lớp JobServiceImpl.
7. Lớp JobServiceImpl thực hiện hàm listJobs().
8. Lớp JobServiceImpl gọi lớp JobRepository.
9. Lớp JobRepository thực hiện hàm findByTenantId().
10. Lớp JobRepository gọi lớp Job.
11. Lớp Job thực hiện khởi tạo đối tượng.
12. Lớp Job trả về kết quả cho lớp JobRepository.
13. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
14. Lớp JobServiceImpl trả về kết quả cho lớp EmployerJobController.
15. Lớp EmployerJobController trả về kết quả cho lớp gateway.
16. Lớp gateway trả về kết quả cho lớp EmployerJobListPage.jsx.
17. Lớp EmployerJobListPage.jsx hiển thị giao diện danh sách tin tuyển dụng kèm trạng thái hiện tại của từng tin cho nhà tuyển dụng.
18. Nhà tuyển dụng thực hiện hành động "Chọn Gửi duyệt" tại tin ở trạng thái Nháp.
19. Lớp EmployerJobListPage.jsx gọi lớp gateway.
20. Lớp gateway thực hiện định tuyến.
21. Lớp gateway gọi lớp JobController.
22. Lớp JobController thực hiện hàm changeStatus().
23. Lớp JobController gọi lớp JobServiceImpl.
24. Lớp JobServiceImpl thực hiện hàm changeStatus() (kiểm tra chuyển trạng thái DRAFT → PENDING_APPROVAL hợp lệ).
25. Lớp JobServiceImpl gọi lớp JobRepository.
26. Lớp JobRepository thực hiện hàm findByIdAndTenantId().
27. Lớp JobRepository gọi lớp Job.
28. Lớp Job thực hiện khởi tạo đối tượng.
29. Lớp Job trả về kết quả cho lớp JobRepository.
30. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
31. Lớp JobServiceImpl gọi lớp JobRepository.
32. Lớp JobRepository thực hiện hàm save().
33. Lớp JobRepository gọi lớp Job.
34. Lớp Job thực hiện khởi tạo đối tượng (trạng thái PENDING_APPROVAL).
35. Lớp Job trả về kết quả cho lớp JobRepository.
36. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
37. Lớp JobServiceImpl gọi lớp JobSearchRepository.
38. Lớp JobSearchRepository thực hiện hàm deleteById() (tin chờ duyệt không được đưa vào chỉ mục tìm kiếm).
39. Lớp JobSearchRepository trả về kết quả cho lớp JobServiceImpl.
40. Lớp JobServiceImpl gọi lớp JobStatusHistoryRepository.
41. Lớp JobStatusHistoryRepository thực hiện hàm save().
42. Lớp JobStatusHistoryRepository gọi lớp JobStatusHistory.
43. Lớp JobStatusHistory thực hiện khởi tạo đối tượng.
44. Lớp JobStatusHistory trả về kết quả cho lớp JobStatusHistoryRepository.
45. Lớp JobStatusHistoryRepository trả về kết quả cho lớp JobServiceImpl.
46. Lớp JobServiceImpl trả về kết quả cho lớp JobController.
47. Lớp JobController trả về kết quả cho lớp gateway.
48. Lớp gateway trả về kết quả cho lớp EmployerJobListPage.jsx.
49. Lớp EmployerJobListPage.jsx tải lại danh sách (lặp lại các bước 2–16) và hiển thị giao diện cho nhà tuyển dụng: tin chuyển sang "Chờ duyệt", cột thao tác hiển thị "Khóa".
50. Quản trị nhân sự thực hiện hành động "Chọn Duyệt tin tuyển dụng".
51. Lớp JobApprovalPage.jsx gọi lớp gateway.
52. Lớp gateway thực hiện định tuyến.
53. Lớp gateway gọi lớp EmployerJobController.
54. Lớp EmployerJobController thực hiện hàm listForTenant().
55. Lớp EmployerJobController gọi lớp JobServiceImpl.
56. Lớp JobServiceImpl thực hiện hàm listJobs().
57. Lớp JobServiceImpl gọi lớp JobRepository.
58. Lớp JobRepository thực hiện hàm findByTenantId().
59. Lớp JobRepository gọi lớp Job.
60. Lớp Job thực hiện khởi tạo đối tượng.
61. Lớp Job trả về kết quả cho lớp JobRepository.
62. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
63. Lớp JobServiceImpl trả về kết quả cho lớp EmployerJobController.
64. Lớp EmployerJobController trả về kết quả cho lớp gateway.
65. Lớp gateway trả về kết quả cho lớp JobApprovalPage.jsx.
66. Lớp JobApprovalPage.jsx lọc các tin có trạng thái PENDING_APPROVAL.
67. Lớp JobApprovalPage.jsx hiển thị giao diện danh sách tin đang chờ duyệt cho quản trị nhân sự.
68. Quản trị nhân sự thực hiện hành động "Chọn Duyệt" tại tin "Senior Backend Engineer".
69. Lớp JobApprovalPage.jsx gọi lớp gateway.
70. Lớp gateway thực hiện định tuyến.
71. Lớp gateway gọi lớp JobController.
72. Lớp JobController thực hiện hàm changeStatus().
73. Lớp JobController gọi lớp JobServiceImpl.
74. Lớp JobServiceImpl thực hiện hàm changeStatus() (kiểm tra vai trò HR_ADMIN và chuyển trạng thái PENDING_APPROVAL → PUBLISHED; đặt ngày đăng, hạn tuyển mặc định 30 ngày nếu chưa có).
75. Lớp JobServiceImpl gọi lớp JobRepository.
76. Lớp JobRepository thực hiện hàm findByIdAndTenantId().
77. Lớp JobRepository gọi lớp Job.
78. Lớp Job thực hiện khởi tạo đối tượng.
79. Lớp Job trả về kết quả cho lớp JobRepository.
80. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
81. Lớp JobServiceImpl gọi lớp JobRepository.
82. Lớp JobRepository thực hiện hàm save().
83. Lớp JobRepository gọi lớp Job.
84. Lớp Job thực hiện khởi tạo đối tượng (trạng thái PUBLISHED).
85. Lớp Job trả về kết quả cho lớp JobRepository.
86. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
87. Lớp JobServiceImpl gọi lớp JobSearchRepository.
88. Lớp JobSearchRepository thực hiện hàm save() (đưa tin vào chỉ mục tìm kiếm Elasticsearch).
89. Lớp JobSearchRepository gọi lớp JobDocument.
90. Lớp JobDocument thực hiện khởi tạo đối tượng.
91. Lớp JobDocument trả về kết quả cho lớp JobSearchRepository.
92. Lớp JobSearchRepository trả về kết quả cho lớp JobServiceImpl.
93. Lớp JobServiceImpl gọi lớp JobStatusHistoryRepository.
94. Lớp JobStatusHistoryRepository thực hiện hàm save().
95. Lớp JobStatusHistoryRepository gọi lớp JobStatusHistory.
96. Lớp JobStatusHistory thực hiện khởi tạo đối tượng.
97. Lớp JobStatusHistory trả về kết quả cho lớp JobStatusHistoryRepository.
98. Lớp JobStatusHistoryRepository trả về kết quả cho lớp JobServiceImpl.
99. Lớp JobServiceImpl gọi lớp JobEventPublisher.
100. Lớp JobEventPublisher thực hiện hàm publishApprovalOutcome() (gửi sự kiện job.approval.outcome với kết quả APPROVED lên RabbitMQ).
101. Lớp JobServiceImpl trả về kết quả cho lớp JobController.
102. Lớp JobController trả về kết quả cho lớp gateway.
103. Lớp gateway trả về kết quả cho lớp JobApprovalPage.jsx.
104. Lớp JobApprovalPage.jsx tải lại danh sách (lặp lại các bước 51–66) và hiển thị giao diện cho quản trị nhân sự; tin đã chuyển sang "Đã đăng" nên không còn trong danh sách chờ duyệt.

Ngoại lệ:
- 66a. Không có tin tuyển dụng nào ở trạng thái chờ duyệt → Lớp JobApprovalPage.jsx hiển thị "Không có tin nào đang chờ duyệt."

## 3. Ứng tuyển trực tiếp vào vị trí

Biểu đồ: `03-ung-tuyen-truc-tiep.puml`

Kịch bản:
1. Ứng viên thực hiện hành động "Chọn Việc làm".
2. Lớp JobSearchPage.jsx gọi lớp gateway.
3. Lớp gateway thực hiện định tuyến.
4. Lớp gateway gọi lớp JobController.
5. Lớp JobController thực hiện hàm search().
6. Lớp JobController gọi lớp JobServiceImpl.
7. Lớp JobServiceImpl thực hiện hàm search().
8. Lớp JobServiceImpl gọi lớp JobSearchRepository.
9. Lớp JobSearchRepository thực hiện hàm search() (truy vấn Elasticsearch các tin Đã đăng và Đã đóng).
10. Lớp JobSearchRepository gọi lớp JobDocument.
11. Lớp JobDocument thực hiện khởi tạo đối tượng.
12. Lớp JobDocument trả về kết quả cho lớp JobSearchRepository.
13. Lớp JobSearchRepository trả về kết quả cho lớp JobServiceImpl.
14. Lớp JobServiceImpl trả về kết quả cho lớp JobController.
15. Lớp JobController trả về kết quả cho lớp gateway.
16. Lớp gateway trả về kết quả cho lớp JobSearchPage.jsx.
17. Lớp JobSearchPage.jsx hiển thị giao diện tìm kiếm việc làm (bộ lọc và danh sách việc làm, sắp xếp Mới nhất) cho ứng viên.
18. Ứng viên thực hiện hành động "Chọn tin Product Analyst Intern".
19. Lớp JobSearchPage.jsx gọi lớp JobDetailPage.jsx.
20. Lớp JobDetailPage.jsx gọi lớp gateway.
21. Lớp gateway thực hiện định tuyến.
22. Lớp gateway gọi lớp JobController.
23. Lớp JobController thực hiện hàm getById().
24. Lớp JobController gọi lớp JobServiceImpl.
25. Lớp JobServiceImpl thực hiện hàm getJobById().
26. Lớp JobServiceImpl gọi lớp JobRepository.
27. Lớp JobRepository thực hiện hàm findById().
28. Lớp JobRepository gọi lớp Job.
29. Lớp Job thực hiện khởi tạo đối tượng.
30. Lớp Job trả về kết quả cho lớp JobRepository.
31. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
32. Lớp JobServiceImpl trả về kết quả cho lớp JobController.
33. Lớp JobController trả về kết quả cho lớp gateway.
34. Lớp gateway trả về kết quả cho lớp JobDetailPage.jsx.
35. Lớp JobDetailPage.jsx hiển thị giao diện chi tiết tin tuyển dụng (Mô tả công việc, Yêu cầu, Quyền lợi) cho ứng viên.
36. Ứng viên thực hiện hành động "Chọn Ứng tuyển ngay".
37. Lớp JobDetailPage.jsx gọi lớp ApplyModal.jsx.
38. Lớp ApplyModal.jsx gọi lớp gateway.
39. Lớp gateway thực hiện định tuyến.
40. Lớp gateway gọi lớp CandidateController.
41. Lớp CandidateController thực hiện hàm listCvs().
42. Lớp CandidateController gọi lớp CandidateServiceImpl.
43. Lớp CandidateServiceImpl thực hiện hàm listCvs().
44. Lớp CandidateServiceImpl gọi lớp CandidateRepository.
45. Lớp CandidateRepository thực hiện hàm findByUserUuid().
46. Lớp CandidateRepository gọi lớp Candidate.
47. Lớp Candidate thực hiện khởi tạo đối tượng.
48. Lớp Candidate trả về kết quả cho lớp CandidateRepository.
49. Lớp CandidateRepository trả về kết quả cho lớp CandidateServiceImpl.
50. Lớp CandidateServiceImpl gọi lớp CandidateCvRepository.
51. Lớp CandidateCvRepository thực hiện hàm findByCandidateId().
52. Lớp CandidateCvRepository gọi lớp CandidateCv.
53. Lớp CandidateCv thực hiện khởi tạo đối tượng.
54. Lớp CandidateCv trả về kết quả cho lớp CandidateCvRepository.
55. Lớp CandidateCvRepository trả về kết quả cho lớp CandidateServiceImpl.
56. Lớp CandidateServiceImpl trả về kết quả cho lớp CandidateController.
57. Lớp CandidateController trả về kết quả cho lớp gateway.
58. Lớp gateway trả về kết quả cho lớp ApplyModal.jsx.
59. Lớp ApplyModal.jsx hiển thị giao diện hộp thoại "Ứng tuyển: Product Analyst Intern" (Chọn CV ứng tuyển, Thư giới thiệu) cho ứng viên.
60. Ứng viên thực hiện hành động "Chọn Tải lên CV mới" và chọn tệp CV.
61. Lớp ApplyModal.jsx gọi lớp gateway.
62. Lớp gateway thực hiện định tuyến.
63. Lớp gateway gọi lớp CandidateController.
64. Lớp CandidateController thực hiện hàm uploadCv().
65. Lớp CandidateController gọi lớp CandidateServiceImpl.
66. Lớp CandidateServiceImpl thực hiện hàm uploadCv() (kiểm tra dung lượng tối đa 5MB và định dạng PDF).
67. Lớp CandidateServiceImpl gọi lớp CandidateRepository.
68. Lớp CandidateRepository thực hiện hàm findByUserUuid().
69. Lớp CandidateRepository gọi lớp Candidate.
70. Lớp Candidate thực hiện khởi tạo đối tượng.
71. Lớp Candidate trả về kết quả cho lớp CandidateRepository.
72. Lớp CandidateRepository trả về kết quả cho lớp CandidateServiceImpl.
73. Lớp CandidateServiceImpl gọi lớp CandidateCvRepository.
74. Lớp CandidateCvRepository thực hiện hàm countByCandidateId() (tối đa 3 CV).
75. Lớp CandidateCvRepository trả về kết quả cho lớp CandidateServiceImpl.
76. Lớp CandidateServiceImpl gọi lớp CandidateCvRepository.
77. Lớp CandidateCvRepository thực hiện hàm findByCandidateIdAndIsDefaultTrue() (bỏ đánh dấu CV mặc định cũ).
78. Lớp CandidateCvRepository trả về kết quả cho lớp CandidateServiceImpl.
79. Lớp CandidateServiceImpl gọi lớp MinioStorageService.
80. Lớp MinioStorageService thực hiện hàm uploadCv() (lưu tệp vào bucket candidate-cvs).
81. Lớp MinioStorageService trả về kết quả cho lớp CandidateServiceImpl.
82. Lớp CandidateServiceImpl gọi lớp CandidateCvRepository.
83. Lớp CandidateCvRepository thực hiện hàm save().
84. Lớp CandidateCvRepository gọi lớp CandidateCv.
85. Lớp CandidateCv thực hiện khởi tạo đối tượng (CV mặc định).
86. Lớp CandidateCv trả về kết quả cho lớp CandidateCvRepository.
87. Lớp CandidateCvRepository trả về kết quả cho lớp CandidateServiceImpl.
88. Lớp CandidateServiceImpl trả về kết quả cho lớp CandidateController.
89. Lớp CandidateController trả về kết quả cho lớp gateway.
90. Lớp gateway trả về kết quả cho lớp ApplyModal.jsx.
91. Lớp ApplyModal.jsx thực hiện hàm loadCvs() (tải lại danh sách CV, lặp lại các bước 38–58).
92. Lớp ApplyModal.jsx hiển thị giao diện với CV vừa tải lên được chọn cho ứng viên.
93. Ứng viên thực hiện hành động "Chọn Nộp hồ sơ".
94. Lớp ApplyModal.jsx gọi lớp gateway.
95. Lớp gateway thực hiện định tuyến.
96. Lớp gateway gọi lớp ApplicationController.
97. Lớp ApplicationController thực hiện hàm submit().
98. Lớp ApplicationController gọi lớp ApplicationService.
99. Lớp ApplicationService thực hiện hàm submit() (kiểm tra vai trò CANDIDATE và Idempotency-Key).
100. Lớp ApplicationService gọi lớp IdempotencyKeyRepository.
101. Lớp IdempotencyKeyRepository thực hiện hàm findById().
102. Lớp IdempotencyKeyRepository trả về kết quả cho lớp ApplicationService (yêu cầu chưa được xử lý trước đó).
103. Lớp ApplicationService gọi lớp InternalJobController.
104. Lớp InternalJobController thực hiện hàm getStatus().
105. Lớp InternalJobController gọi lớp JobServiceImpl.
106. Lớp JobServiceImpl thực hiện hàm getInternalStatus().
107. Lớp JobServiceImpl gọi lớp JobRepository.
108. Lớp JobRepository thực hiện hàm findById().
109. Lớp JobRepository gọi lớp Job.
110. Lớp Job thực hiện khởi tạo đối tượng.
111. Lớp Job trả về kết quả cho lớp JobRepository.
112. Lớp JobRepository trả về kết quả cho lớp JobServiceImpl.
113. Lớp JobServiceImpl trả về kết quả cho lớp InternalJobController.
114. Lớp InternalJobController trả về kết quả cho lớp ApplicationService (tin ở trạng thái PUBLISHED).
115. Lớp ApplicationService gọi lớp InternalCandidateController.
116. Lớp InternalCandidateController thực hiện hàm getCv().
117. Lớp InternalCandidateController gọi lớp CandidateServiceImpl.
118. Lớp CandidateServiceImpl thực hiện hàm getCvForInternalVerification().
119. Lớp CandidateServiceImpl gọi lớp CandidateCvRepository.
120. Lớp CandidateCvRepository thực hiện hàm findById().
121. Lớp CandidateCvRepository gọi lớp CandidateCv.
122. Lớp CandidateCv thực hiện khởi tạo đối tượng.
123. Lớp CandidateCv trả về kết quả cho lớp CandidateCvRepository.
124. Lớp CandidateCvRepository trả về kết quả cho lớp CandidateServiceImpl.
125. Lớp CandidateServiceImpl trả về kết quả cho lớp InternalCandidateController.
126. Lớp InternalCandidateController trả về kết quả cho lớp ApplicationService (CV hợp lệ và thuộc về ứng viên).
127. Lớp ApplicationService gọi lớp ApplicationRepository.
128. Lớp ApplicationRepository thực hiện hàm existsByJobIdAndCandidateId().
129. Lớp ApplicationRepository trả về kết quả cho lớp ApplicationService (ứng viên chưa ứng tuyển vị trí này).
130. Lớp ApplicationService gọi lớp PipelineStageRepository.
131. Lớp PipelineStageRepository thực hiện hàm findFirstByJobIdAndTenantIdOrderBySequenceOrder().
132. Lớp PipelineStageRepository gọi lớp PipelineStage.
133. Lớp PipelineStage thực hiện khởi tạo đối tượng (giai đoạn đầu tiên "New").
134. Lớp PipelineStage trả về kết quả cho lớp PipelineStageRepository.
135. Lớp PipelineStageRepository trả về kết quả cho lớp ApplicationService.
136. Lớp ApplicationService gọi lớp ApplicationRepository.
137. Lớp ApplicationRepository thực hiện hàm saveAndFlush().
138. Lớp ApplicationRepository gọi lớp Application.
139. Lớp Application thực hiện khởi tạo đối tượng.
140. Lớp Application trả về kết quả cho lớp ApplicationRepository.
141. Lớp ApplicationRepository trả về kết quả cho lớp ApplicationService.
142. Lớp ApplicationService gọi lớp ApplicationStageHistoryRepository.
143. Lớp ApplicationStageHistoryRepository thực hiện hàm save().
144. Lớp ApplicationStageHistoryRepository gọi lớp ApplicationStageHistory.
145. Lớp ApplicationStageHistory thực hiện khởi tạo đối tượng ("Application submitted").
146. Lớp ApplicationStageHistory trả về kết quả cho lớp ApplicationStageHistoryRepository.
147. Lớp ApplicationStageHistoryRepository trả về kết quả cho lớp ApplicationService.
148. Lớp ApplicationService gọi lớp IdempotencyKeyRepository.
149. Lớp IdempotencyKeyRepository thực hiện hàm save().
150. Lớp IdempotencyKeyRepository gọi lớp IdempotencyKey.
151. Lớp IdempotencyKey thực hiện khởi tạo đối tượng.
152. Lớp IdempotencyKey trả về kết quả cho lớp IdempotencyKeyRepository.
153. Lớp IdempotencyKeyRepository trả về kết quả cho lớp ApplicationService.
154. Lớp ApplicationService gọi lớp InternalUserController.
155. Lớp InternalUserController thực hiện hàm getTenantRecruiters().
156. Lớp InternalUserController gọi lớp UserRepository.
157. Lớp UserRepository thực hiện hàm findByTenantIdAndStatus().
158. Lớp UserRepository gọi lớp User.
159. Lớp User thực hiện khởi tạo đối tượng.
160. Lớp User trả về kết quả cho lớp UserRepository.
161. Lớp UserRepository trả về kết quả cho lớp InternalUserController.
162. Lớp InternalUserController trả về kết quả cho lớp ApplicationService (danh sách Recruiter/HR Admin của doanh nghiệp).
163. Lớp ApplicationService gọi lớp NotificationPublisher.
164. Lớp NotificationPublisher thực hiện hàm publish() (gửi thông báo "Có hồ sơ ứng tuyển mới" tới từng nhà tuyển dụng qua Kafka).
165. Lớp ApplicationService trả về kết quả cho lớp ApplicationController.
166. Lớp ApplicationController trả về kết quả cho lớp gateway.
167. Lớp gateway trả về kết quả cho lớp ApplyModal.jsx.
168. Lớp ApplyModal.jsx hiển thị giao diện "Nộp hồ sơ thành công!" và thông điệp "Nhà tuyển dụng sẽ xem xét hồ sơ và liên hệ với bạn trong thời gian sớm nhất." cho ứng viên.

Ngoại lệ:
- 66a. Ứng viên tải lên CV có dung lượng quá 5MB → Lớp CandidateServiceImpl từ chối với lỗi ERR_FILE_TOO_LARGE → Lớp ApplyModal.jsx hiển thị "File size exceeds 5MB limit".
- 129a. Ứng viên đã nộp hồ sơ vào vị trí này trước đó → Lớp ApplicationRepository trả về đã tồn tại, lớp ApplicationService từ chối với lỗi 409 ERR_DUPLICATE_APPLICATION "Candidate has already applied to this job" → Lớp ApplyModal.jsx hiển thị "Bạn đã nộp hồ sơ ứng tuyển vào vị trí này trước đó."
