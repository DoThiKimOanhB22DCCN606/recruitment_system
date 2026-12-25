# So sánh mô hình gốc và mô hình tinh chỉnh E9 trên dữ liệu công khai

<!-- Tệp này do eval/benchmark_charts.py sinh ra từ results.json. Sửa script, không sửa trực tiếp tệp. -->

## Thiết lập

- **Mô hình gốc:** `sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2`, đúng phiên bản dùng để huấn luyện E9.
- **Mô hình tinh chỉnh:** `E9_biencoder_combined`.
- **Đối chứng:** TF-IDF, so khớp theo từ và đọc toàn bộ văn bản.
- Hai mô hình nhận cùng văn bản và cùng giới hạn 128 token. Điểm dùng để xếp hạng là cosine, không dùng ngưỡng.

| Bộ dữ liệu | Nội dung | Nhãn | Vai trò |
|---|---|---|---|
| [TalentCLEF 2026, Task A](https://doi.org/10.5281/zenodo.19652670), tập phát triển | 10 tin tuyển dụng × 472 CV cho mỗi thứ tiếng (Anh, Tây Ban Nha) | Phù hợp / không phù hợp, do chuyên gia gán | Đánh giá chính |
| [HZeroxium/cv-job](https://huggingface.co/datasets/HZeroxium/cv-job) | 1603 CV tiếng Việt dạng một câu, mỗi CV đi với hai công việc | Không có tài liệu mô tả cách gán | Đánh giá bổ sung |

**Chỉ số chính:** MAP (Mean Average Precision), chỉ số chính thức của TalentCLEF. Với HZeroxium, chỉ số là tỉ lệ cặp
mà công việc phù hợp có điểm cao hơn công việc không phù hợp, tính trên 1008 CV có một công việc không phù hợp.

## Kết quả

| Bộ dữ liệu | Chỉ số | Mô hình gốc | E9 | TF-IDF | E9 − gốc [KTC 95%] |
|---|---|---|---|---|---|
| TalentCLEF, tiếng Anh | **MAP** | 0,706 | 0,762 | 0,851 | +0,056 [−0,026; +0,135] |
|  | NDCG@10 | 0,927 | 0,901 | 0,917 | −0,026 [−0,123; +0,045] |
|  | ROC-AUC | 0,907 | 0,932 | 0,963 | +0,025 [+0,004; +0,048] |
| TalentCLEF, tiếng Tây Ban Nha | **MAP** | 0,647 | 0,660 | 0,836 | +0,013 [−0,042; +0,069] |
|  | NDCG@10 | 0,868 | 0,900 | 0,903 | +0,031 [−0,024; +0,079] |
|  | ROC-AUC | 0,899 | 0,899 | 0,958 | +0,000 [−0,022; +0,024] |
| TalentCLEF, gộp hai thứ tiếng | **MAP** | 0,676 | 0,711 | 0,844 | +0,035 [−0,015; +0,088] |
| HZeroxium, tiếng Việt | **Tỉ lệ xếp đúng** | 0,948 | 0,943 | 0,907 | −0,005 [−0,015; +0,006] |

KTC 95%: khoảng tin cậy 95%, tính bằng bootstrap theo cặp. Khoảng chứa 0 nghĩa là chênh lệch có thể do ngẫu nhiên.

![Điểm của ba phương pháp trên chỉ số chính](bieu-do-diem.png)

![Chênh lệch giữa E9 và mô hình gốc](bieu-do-chenh-lech.png)

## Nhận xét

1. **Trên TalentCLEF:** chưa đủ bằng chứng để kết luận E9 khác mô hình gốc (khoảng tin cậy chứa 0). Chênh lệch MAP là +0,035 [−0,015; +0,088].
2. **Trên dữ liệu tiếng Việt:** chưa đủ bằng chứng để kết luận E9 khác mô hình gốc (khoảng tin cậy chứa 0). Chênh lệch là −0,005 [−0,015; +0,006].
3. **So với TF-IDF trên TalentCLEF:** chênh lệch MAP của E9 là −0,132 [−0,182; −0,092]. Hai mô hình chỉ đọc trung bình
   18% nội dung mỗi văn bản do giới hạn 128 token, còn TF-IDF đọc toàn bộ.

## Kết hợp E9 với TF-IDF

Hai điểm được đưa về cùng thang đo (chuẩn hoá z-score) rồi lấy trung bình với trọng số bằng nhau. Cách kết hợp này
được chọn trước khi xem kết quả.

| Bộ dữ liệu | E9 | TF-IDF | E9 + TF-IDF | Mô hình gốc + TF-IDF |
|---|---|---|---|---|
| TalentCLEF, gộp hai thứ tiếng (MAP) | 0,711 | 0,844 | 0,864 | 0,848 |
| HZeroxium, tiếng Việt (tỉ lệ xếp đúng) | 0,943 | 0,907 | 0,946 | 0,944 |
| CV mẫu của hệ thống (NDCG@10, nhãn nháp) | 0,928 | 0,940 | 0,968 | 0,958 |

Chênh lệch của E9 + TF-IDF so với từng phương pháp [KTC 95%]:

| Bộ dữ liệu | so với E9 | so với TF-IDF | so với mô hình gốc + TF-IDF |
|---|---|---|---|
| TalentCLEF, gộp hai thứ tiếng (MAP) | +0,153 [+0,116; +0,198] | +0,021 [−0,000; +0,046] | +0,016 [−0,000; +0,036] |
| HZeroxium, tiếng Việt (tỉ lệ xếp đúng) | +0,003 [−0,009; +0,015] | +0,039 [+0,025; +0,054] | +0,002 [−0,006; +0,010] |
| CV mẫu của hệ thống (NDCG@10, nhãn nháp) | +0,040 [+0,004; +0,085] | +0,029 [−0,006; +0,071] | +0,011 [−0,018; +0,046] |

![Kết hợp E9 với TF-IDF](bieu-do-ket-hop.png)

1. **So với chỉ dùng E9** (TalentCLEF): cao hơn, khoảng tin cậy không chứa 0.
2. **So với chỉ dùng TF-IDF** (TalentCLEF): chưa kết luận được, khoảng tin cậy chứa 0.
3. **So với mô hình gốc + TF-IDF** (TalentCLEF): chưa kết luận được, khoảng tin cậy chứa 0. Vì vậy chưa thể coi mức tăng là nhờ tinh chỉnh.
4. **Ảnh hưởng của giới hạn 128 token:** khi TF-IDF cũng chỉ đọc 128 token đầu, MAP giảm từ 0,844 xuống
   0,773. Giới hạn này giải thích khoảng 53% khoảng cách giữa TF-IDF và E9.
5. **Trên CV mẫu của hệ thống:** nếu bỏ 3 tin cũ rất ngắn bằng tiếng Anh, mức tăng so với E9 chỉ còn +0,008 [−0,002; +0,021].

## Hạn chế

- TalentCLEF chỉ có 10 tin tuyển dụng (hai thứ tiếng là bản dịch của nhau), nên chỉ phát hiện được chênh lệch lớn.
  Nhãn do chuyên gia gán, nhưng CV và tin tuyển dụng là văn bản tổng hợp. Bộ này không có tiếng Việt.
- CV trong HZeroxium chỉ dài một câu, ngắn hơn nhiều so với CV thật; nguồn gốc nhãn không được công bố.
- Danh sách dữ liệu huấn luyện của E9 không còn, nên không loại trừ được khả năng E9 đã gặp một phần dữ liệu HZeroxium.
- CV trong hai bộ công khai là văn bản thô, chưa qua bộ tách CV của hệ thống, nên kết quả không phản ánh trực tiếp chất lượng gợi ý trong ứng dụng.

## Trích dẫn

- TalentCLEF 2026 corpus. Zenodo. https://doi.org/10.5281/zenodo.19652670 (giấy phép CC BY 4.0).
- Overview of the TalentCLEF 2026: Skill and Job Title Intelligence for Human Capital Management. https://arxiv.org/abs/2606.31692
- HZeroxium/cv-job. Hugging Face. https://huggingface.co/datasets/HZeroxium/cv-job (không ghi giấy phép).
