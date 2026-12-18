import re

from docx import Document
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT, WD_ROW_HEIGHT_RULE
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Pt
from docx.text.run import Run


SOURCE = "Bao cao - ban Word dang mo.docx"
OUTPUT = "Bao cao do an - Da dinh dang bang.docx"


def format_paragraph(p, alignment=None, bold=False):
    fmt = p.paragraph_format
    fmt.space_before = Pt(0)
    fmt.space_after = Pt(0)
    fmt.line_spacing = 1.0
    fmt.first_line_indent = Pt(0)
    spacing = p._p.get_or_add_pPr().spacing
    for name in ("beforeAutospacing", "afterAutospacing", "beforeLines", "afterLines"):
        spacing.attrib.pop(qn("w:" + name), None)
    if alignment is not None:
        p.alignment = alignment
    for element in p._p.xpath(".//w:r[not(ancestor::w:drawing)]"):
        run = Run(element, p)
        run.font.name = "Times New Roman"
        run.font.size = Pt(12)
        props = element.get_or_add_rPr()
        for attr in ("asciiTheme", "hAnsiTheme", "eastAsiaTheme", "cstheme", "csTheme"):
            props.rFonts.attrib.pop(qn("w:" + attr), None)
        for attr in ("eastAsia", "cs"):
            props.rFonts.set(qn("w:" + attr), "Times New Roman")
        if bold and run.text.strip():
            run.bold = True


def set_margins(props, tag):
    margins = props.find(qn("w:" + tag))
    if margins is None:
        margins = OxmlElement("w:" + tag)
        if tag == "tblCellMar":
            props.insert_element_before(margins, "w:tblLook", "w:tblCaption", "w:tblDescription")
        else:
            props.insert_element_before(margins, "w:textDirection", "w:tcFitText", "w:vAlign")
    for edge in list(margins):
        if edge.tag in (qn("w:start"), qn("w:end")):
            margins.remove(edge)
    for side in ("top", "left", "bottom", "right"):
        key = qn("w:" + side)
        edge = margins.find(key)
        if edge is None:
            edge = OxmlElement("w:" + side)
            margins.append(edge)
        edge.set(qn("w:w"), "68")
        edge.set(qn("w:type"), "dxa")


doc = Document(SOURCE)
table_count = caption_count = 0
for idx, table in enumerate(doc.tables):
    # The first four tables lay out the cover and signature blocks.
    if idx < 4:
        continue
    table_count += 1
    set_margins(table._tbl.tblPr, "tblCellMar")
    use_case = table.rows[0].cells[0].text.strip().casefold() == "use case"
    if not use_case:
        row_pr = table.rows[0]._tr.get_or_add_trPr()
        marker = row_pr.find(qn("w:tblHeader"))
        if marker is None:
            marker = OxmlElement("w:tblHeader")
            row_pr.insert_element_before(marker, "w:tblCellSpacing", "w:jc", "w:hidden")
        marker.set(qn("w:val"), "1")
    seen = set()
    for i, row in enumerate(table.rows):
        if row.height_rule == WD_ROW_HEIGHT_RULE.EXACTLY:
            row.height_rule = WD_ROW_HEIGHT_RULE.AT_LEAST
        for j, cell in enumerate(row.cells):
            if cell._tc in seen:
                continue
            seen.add(cell._tc)
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            if cell._tc.tcPr.find(qn("w:tcMar")) is not None:
                set_margins(cell._tc.tcPr, "tcMar")
            header = i == 0
            numeric = bool(re.fullmatch(r"[+−-]?\d[\d., ]*%?", cell.text.strip()))
            alignment = WD_ALIGN_PARAGRAPH.CENTER if header or numeric else WD_ALIGN_PARAGRAPH.LEFT
            for p in cell.paragraphs:
                format_paragraph(p, alignment, header or (use_case and j == 0))

for p in doc.paragraphs:
    numbered_caption = re.match(r"^(?:Hình|Bảng)\s+\d+[.-]\d+\b", p.text.strip(), re.I)
    if p.style.name == "Caption" or (numbered_caption and p.style.name in ("Normal", "No Spacing")):
        format_paragraph(p)
        caption_count += 1

doc.save(OUTPUT)
print(f"Updated {table_count} tables and {caption_count} captions")
