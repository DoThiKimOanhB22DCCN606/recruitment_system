"""Charts and the Vietnamese results page for eval/benchmark.py, built only from benchmark/results.json.

Usage (from services/ai-matching):  python eval/benchmark_charts.py      (needs matplotlib)
"""
from __future__ import annotations

import json
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402

OUT = Path(__file__).resolve().parent / "benchmark"
INK, MUTED, GRID = "#191919", "#666666", "#e6e6e6"
SERIES = {"OG": ("Mô hình gốc", "#257de0"), "FT": ("E9 (tinh chỉnh)", "#f47230"), "TF-IDF": ("TF-IDF", "#00b894"),
          "FT+TF": ("Kết hợp E9 + TF-IDF", "#6a4ce2")}
ALONE = ("OG", "FT", "TF-IDF")

plt.rcParams.update({"font.family": ["Segoe UI", "Arial", "DejaVu Sans"], "font.size": 10.5, "text.color": INK,
                     "axes.labelcolor": MUTED, "xtick.color": INK, "ytick.color": MUTED, "axes.edgecolor": GRID})


def vn(value: float, digits: int = 3, sign: bool = False) -> str:
    return f"{value:{'+' if sign else ''}.{digits}f}".replace(".", ",").replace("-", "−")


def ci(d: dict) -> str:
    return f"{vn(d['delta'], sign=True)} [{vn(d['ci95'][0], sign=True)}; {vn(d['ci95'][1], sign=True)}]"


def plain(ax) -> None:
    for side in ("top", "right", "left"):
        ax.spines[side].set_visible(False)
    ax.tick_params(length=0)
    ax.set_axisbelow(True)


def scores_chart(r: dict) -> None:
    panels = [("TalentCLEF 2026: MAP", [("Tiếng Anh", r["talentclef_en"]["map"]), ("Tiếng Tây Ban Nha", r["talentclef_es"]["map"])]),
              ("HZeroxium: tỉ lệ xếp đúng việc phù hợp lên trên", [("Tiếng Việt", r["hzeroxium"]["accuracy"])])]
    fig, axes = plt.subplots(1, 2, figsize=(8.6, 4.1), dpi=200, width_ratios=[2, 1.35], sharey=True)
    for ax, (title, groups) in zip(axes, panels):
        for g, (_, values) in enumerate(groups):
            for i, name in enumerate(ALONE):
                color = SERIES[name][1]
                x = g + (i - 1) * 0.25
                ax.bar(x, values[name], width=0.225, color=color)
                ax.text(x, values[name] + 0.015, vn(values[name]), ha="center", va="bottom", fontsize=9.5,
                        bbox={"facecolor": "white", "edgecolor": "none", "pad": 1})
        ax.set_xticks(range(len(groups)), [label for label, _ in groups])
        ax.set_xlim(-0.55, len(groups) - 0.45)
        ax.set_ylim(0, 1.05)
        ax.set_yticks([0, 0.25, 0.5, 0.75, 1], ["0", "0,25", "0,50", "0,75", "1,00"])
        ax.grid(axis="y", color=GRID, linewidth=0.8, zorder=0)
        ax.set_title(title, loc="left", fontsize=10.5, color=INK, pad=10)
        plain(ax)
    handles = [plt.Rectangle((0, 0), 1, 1, color=color) for _, color in (SERIES[m] for m in ALONE)]
    fig.legend(handles, [SERIES[m][0] for m in ALONE], loc="upper left", ncols=3, frameon=False,
               bbox_to_anchor=(0.045, 1.0), handlelength=1, handleheight=1)
    fig.tight_layout(rect=(0, 0, 1, 0.92), w_pad=2.5)
    fig.savefig(OUT / "bieu-do-diem.png", facecolor="white")
    plt.close(fig)


def difference_chart(r: dict) -> None:
    rows = [("TalentCLEF, tiếng Anh (MAP)", r["talentclef_en"]["map"]), ("TalentCLEF, tiếng Tây Ban Nha (MAP)", r["talentclef_es"]["map"]),
            ("TalentCLEF, gộp hai thứ tiếng (MAP)", r["talentclef_all"]["map"]), ("HZeroxium, tiếng Việt (tỉ lệ xếp đúng)", r["hzeroxium"]["accuracy"])]
    fig, ax = plt.subplots(figsize=(8.6, 3.3), dpi=200)
    edge = max(abs(v) for _, m in rows for v in m["FT-OG"]["ci95"]) * 1.12
    for y, (_, metric) in enumerate(reversed(rows)):
        d = metric["FT-OG"]
        ax.plot(d["ci95"], [y, y], color=SERIES["FT"][1], linewidth=2, solid_capstyle="round")
        ax.plot(d["delta"], y, "o", color=SERIES["FT"][1], markersize=9, markeredgecolor="white", markeredgewidth=1.5)
        ax.text(1.02, y, ci(d), transform=ax.get_yaxis_transform(), va="center", fontsize=9.5)
    ax.axvline(0, color=MUTED, linewidth=1.5, linestyle=(0, (6, 4)), zorder=1.8)
    ax.set_yticks(range(len(rows)), [label for label, _ in reversed(rows)], color=INK)
    ax.set_ylim(-0.6, len(rows) - 0.4)
    ax.set_xlim(-edge, edge)
    ax.xaxis.set_major_formatter(lambda v, _: vn(v, 2, sign=True) if abs(v) > 1e-9 else "0")
    ax.tick_params(axis="x", colors=MUTED)
    ax.set_xticks([x for x in ax.get_xticks() if abs(x) > 1e-9 and abs(x) < edge] + [0])
    ax.grid(axis="x", color=GRID, linewidth=0.8)
    ax.get_xgridlines()[-1].set_visible(False)      # zero has its own line
    ax.set_xlabel("← mô hình gốc tốt hơn        Chênh lệch E9 − mô hình gốc        E9 tốt hơn →")
    plain(ax)
    fig.tight_layout()
    fig.savefig(OUT / "bieu-do-chenh-lech.png", facecolor="white", bbox_inches="tight")
    plt.close(fig)


def hybrid_chart(h: dict) -> None:
    groups = [("TalentCLEF\n(MAP)", "talentclef_all_map"), ("HZeroxium, tiếng Việt\n(tỉ lệ xếp đúng)", "hzeroxium_accuracy"),
              ("CV mẫu của hệ thống\n(NDCG@10, nhãn nháp)", "seed_ndcg10")]
    fig, ax = plt.subplots(figsize=(8.6, 4.2), dpi=200)
    methods = ("FT", "TF-IDF", "FT+TF")
    for g, (_, key) in enumerate(groups):
        for i, name in enumerate(methods):
            x, value = g + (i - 1) * 0.25, h[key]["mean"][name]
            ax.bar(x, value, width=0.225, color=SERIES[name][1])
            ax.text(x, value + 0.015, vn(value), ha="center", va="bottom", fontsize=9.5,
                    bbox={"facecolor": "white", "edgecolor": "none", "pad": 1})
    ax.set_xticks(range(len(groups)), [label for label, _ in groups])
    ax.set_ylim(0, 1.05)
    ax.set_yticks([0, 0.25, 0.5, 0.75, 1], ["0", "0,25", "0,50", "0,75", "1,00"])
    ax.grid(axis="y", color=GRID, linewidth=0.8, zorder=0)
    plain(ax)
    fig.legend([plt.Rectangle((0, 0), 1, 1, color=SERIES[m][1]) for m in methods], [SERIES[m][0] for m in methods],
               loc="upper left", ncols=3, frameon=False, bbox_to_anchor=(0.045, 1.0), handlelength=1, handleheight=1)
    fig.tight_layout(rect=(0, 0, 1, 0.92))
    fig.savefig(OUT / "bieu-do-ket-hop.png", facecolor="white")
    plt.close(fig)


def difference(d: dict) -> str:
    if d["ci95"][0] > 0:
        return "cao hơn, khoảng tin cậy không chứa 0"
    if d["ci95"][1] < 0:
        return "thấp hơn, khoảng tin cậy không chứa 0"
    return "chưa kết luận được, khoảng tin cậy chứa 0"


def hybrid_section(h: dict) -> str:
    names = [("TalentCLEF, gộp hai thứ tiếng (MAP)", "talentclef_all_map"), ("HZeroxium, tiếng Việt (tỉ lệ xếp đúng)", "hzeroxium_accuracy"),
             ("CV mẫu của hệ thống (NDCG@10, nhãn nháp)", "seed_ndcg10")]
    scores = "\n".join(f"| {label} | " + " | ".join(vn(h[key]["mean"][m]) for m in ("FT", "TF-IDF", "FT+TF", "OG+TF")) + " |" for label, key in names)
    gains = "\n".join(f"| {label} | " + " | ".join(ci(h[key]["delta"][f"FT+TF - {m}"]) for m in ("FT", "TF-IDF", "OG+TF")) + " |" for label, key in names)
    main, mean = h["talentclef_all_map"]["delta"], h["talentclef_all_map"]["mean"]
    lead, seen = mean["TF-IDF"] - mean["FT"], mean["TF-IDF"] - mean["TF-128"]
    legacy = h["seed_ndcg10_without_legacy_jobs"]["delta"]["FT+TF - FT"]
    return f"""## Kết hợp E9 với TF-IDF

Hai điểm được đưa về cùng thang đo (chuẩn hoá z-score) rồi lấy trung bình với trọng số bằng nhau. Cách kết hợp này
được chọn trước khi xem kết quả.

| Bộ dữ liệu | E9 | TF-IDF | E9 + TF-IDF | Mô hình gốc + TF-IDF |
|---|---|---|---|---|
{scores}

Chênh lệch của E9 + TF-IDF so với từng phương pháp [KTC 95%]:

| Bộ dữ liệu | so với E9 | so với TF-IDF | so với mô hình gốc + TF-IDF |
|---|---|---|---|
{gains}

![Kết hợp E9 với TF-IDF](bieu-do-ket-hop.png)

1. **So với chỉ dùng E9** (TalentCLEF): {difference(main['FT+TF - FT'])}.
2. **So với chỉ dùng TF-IDF** (TalentCLEF): {difference(main['FT+TF - TF-IDF'])}.
3. **So với mô hình gốc + TF-IDF** (TalentCLEF): {difference(main['FT+TF - OG+TF'])}. Vì vậy chưa thể coi mức tăng là nhờ tinh chỉnh.
4. **Ảnh hưởng của giới hạn 128 token:** khi TF-IDF cũng chỉ đọc 128 token đầu, MAP giảm từ {vn(mean['TF-IDF'])} xuống
   {vn(mean['TF-128'])}. Giới hạn này giải thích khoảng {seen / lead:.0%} khoảng cách giữa TF-IDF và E9.
5. **Trên CV mẫu của hệ thống:** nếu bỏ 3 tin cũ rất ngắn bằng tiếng Anh, mức tăng so với E9 chỉ còn {ci(legacy)}.
"""


def verdict(d: dict) -> str:
    if d["ci95"][0] > 0:
        return "E9 tốt hơn mô hình gốc một cách có ý nghĩa thống kê"
    if d["ci95"][1] < 0:
        return "E9 kém hơn mô hình gốc một cách có ý nghĩa thống kê"
    return "chưa đủ bằng chứng để kết luận E9 khác mô hình gốc (khoảng tin cậy chứa 0)"


def page(data: dict, hybrid: dict | None) -> str:
    r, info = data["results"], data["details"]
    table = [("TalentCLEF, tiếng Anh", "**MAP**", r["talentclef_en"]["map"]), ("", "NDCG@10", r["talentclef_en"]["ndcg10"]),
             ("", "ROC-AUC", r["talentclef_en"]["auc"]), ("TalentCLEF, tiếng Tây Ban Nha", "**MAP**", r["talentclef_es"]["map"]),
             ("", "NDCG@10", r["talentclef_es"]["ndcg10"]), ("", "ROC-AUC", r["talentclef_es"]["auc"]),
             ("TalentCLEF, gộp hai thứ tiếng", "**MAP**", r["talentclef_all"]["map"]),
             ("HZeroxium, tiếng Việt", "**Tỉ lệ xếp đúng**", r["hzeroxium"]["accuracy"])]
    lines = "\n".join(f"| {name} | {metric} | {vn(m['OG'])} | {vn(m['FT'])} | {vn(m['TF-IDF'])} | {ci(m['FT-OG'])} |"
                      for name, metric, m in table)
    main, vietnamese, lexical = r["talentclef_all"]["map"], r["hzeroxium"]["accuracy"], r["talentclef_all"]["map"]["FT-TF-IDF"]
    read = info["share_of_text_read"]
    return f"""# So sánh mô hình gốc và mô hình tinh chỉnh E9 trên dữ liệu công khai

<!-- Tệp này do eval/benchmark_charts.py sinh ra từ results.json. Sửa script, không sửa trực tiếp tệp. -->

## Thiết lập

- **Mô hình gốc:** `{data['base_model']}`, đúng phiên bản dùng để huấn luyện E9.
- **Mô hình tinh chỉnh:** `{data['ft_model']}`.
- **Đối chứng:** TF-IDF, so khớp theo từ và đọc toàn bộ văn bản.
- Hai mô hình nhận cùng văn bản và cùng giới hạn 128 token. Điểm dùng để xếp hạng là cosine, không dùng ngưỡng.

| Bộ dữ liệu | Nội dung | Nhãn | Vai trò |
|---|---|---|---|
| [TalentCLEF 2026, Task A](https://doi.org/10.5281/zenodo.19652670), tập phát triển | {info['talentclef_jobs']} tin tuyển dụng × {info['talentclef_cvs']} CV cho mỗi thứ tiếng (Anh, Tây Ban Nha) | Phù hợp / không phù hợp, do chuyên gia gán | Đánh giá chính |
| [HZeroxium/cv-job](https://huggingface.co/datasets/HZeroxium/cv-job) | {info['hzeroxium_cvs']} CV tiếng Việt dạng một câu, mỗi CV đi với hai công việc | Không có tài liệu mô tả cách gán | Đánh giá bổ sung |

**Chỉ số chính:** MAP (Mean Average Precision), chỉ số chính thức của TalentCLEF. Với HZeroxium, chỉ số là tỉ lệ cặp
mà công việc phù hợp có điểm cao hơn công việc không phù hợp, tính trên {info['hzeroxium_with_wrong_job']} CV có một công việc không phù hợp.

## Kết quả

| Bộ dữ liệu | Chỉ số | Mô hình gốc | E9 | TF-IDF | E9 − gốc [KTC 95%] |
|---|---|---|---|---|---|
{lines}

KTC 95%: khoảng tin cậy 95%, tính bằng bootstrap theo cặp. Khoảng chứa 0 nghĩa là chênh lệch có thể do ngẫu nhiên.

![Điểm của ba phương pháp trên chỉ số chính](bieu-do-diem.png)

![Chênh lệch giữa E9 và mô hình gốc](bieu-do-chenh-lech.png)

## Nhận xét

1. **Trên TalentCLEF:** {verdict(main['FT-OG'])}. Chênh lệch MAP là {ci(main['FT-OG'])}.
2. **Trên dữ liệu tiếng Việt:** {verdict(vietnamese['FT-OG'])}. Chênh lệch là {ci(vietnamese['FT-OG'])}.
3. **So với TF-IDF trên TalentCLEF:** chênh lệch MAP của E9 là {ci(lexical)}. Hai mô hình chỉ đọc trung bình
   {read['talentclef']:.0%} nội dung mỗi văn bản do giới hạn 128 token, còn TF-IDF đọc toàn bộ.

{hybrid_section(hybrid) if hybrid else ""}
## Hạn chế

- TalentCLEF chỉ có {info['talentclef_jobs']} tin tuyển dụng (hai thứ tiếng là bản dịch của nhau), nên chỉ phát hiện được chênh lệch lớn.
  Nhãn do chuyên gia gán, nhưng CV và tin tuyển dụng là văn bản tổng hợp. Bộ này không có tiếng Việt.
- CV trong HZeroxium chỉ dài một câu, ngắn hơn nhiều so với CV thật; nguồn gốc nhãn không được công bố.
- Danh sách dữ liệu huấn luyện của E9 không còn, nên không loại trừ được khả năng E9 đã gặp một phần dữ liệu HZeroxium.
- CV trong hai bộ công khai là văn bản thô, chưa qua bộ tách CV của hệ thống, nên kết quả không phản ánh trực tiếp chất lượng gợi ý trong ứng dụng.

## Trích dẫn

- TalentCLEF 2026 corpus. Zenodo. https://doi.org/10.5281/zenodo.19652670 (giấy phép CC BY 4.0).
- Overview of the TalentCLEF 2026: Skill and Job Title Intelligence for Human Capital Management. https://arxiv.org/abs/2606.31692
- HZeroxium/cv-job. Hugging Face. https://huggingface.co/datasets/HZeroxium/cv-job (không ghi giấy phép).
"""


def main() -> None:
    data = json.loads((OUT / "results.json").read_text(encoding="utf-8"))
    scores_chart(data["results"])
    difference_chart(data["results"])
    hybrid_file = OUT / "hybrid.json"
    hybrid = json.loads(hybrid_file.read_text(encoding="utf-8")) if hybrid_file.exists() else None
    if hybrid:
        hybrid_chart(hybrid)
    (OUT / "ket-qua.md").write_text(page(data, hybrid), encoding="utf-8")
    print("wrote", ", ".join(sorted(p.name for p in OUT.iterdir())))


if __name__ == "__main__":
    main()
