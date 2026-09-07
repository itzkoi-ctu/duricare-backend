from pathlib import Path

from docx import Document
from docx.enum.section import WD_SECTION
from docx.enum.text import WD_ALIGN_PARAGRAPH, WD_BREAK, WD_LINE_SPACING
from docx.enum.table import WD_TABLE_ALIGNMENT, WD_CELL_VERTICAL_ALIGNMENT
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt, RGBColor


OUT_PATH = Path(r"E:\CTU\LuanVan\duricare-backend\DuriCare_Proposal.docx")


def set_run_font(run, *, name="Calibri", size=11, bold=False, italic=False, color="000000"):
    run.font.name = name
    run._element.rPr.rFonts.set(qn("w:eastAsia"), name)
    run.font.size = Pt(size)
    run.font.bold = bold
    run.font.italic = italic
    run.font.color.rgb = RGBColor.from_string(color)


def set_paragraph_format(paragraph, *, before=0, after=8, line=1.33, align=WD_ALIGN_PARAGRAPH.JUSTIFY):
    fmt = paragraph.paragraph_format
    fmt.space_before = Pt(before)
    fmt.space_after = Pt(after)
    fmt.line_spacing_rule = WD_LINE_SPACING.MULTIPLE
    fmt.line_spacing = line
    paragraph.alignment = align


def shade_cell(cell, fill):
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = OxmlElement("w:shd")
    shd.set(qn("w:fill"), fill)
    tc_pr.append(shd)


def set_cell_width(cell, width_inches):
    cell.width = Inches(width_inches)
    tc = cell._tc
    tc_pr = tc.get_or_add_tcPr()
    tc_w = tc_pr.first_child_found_in("w:tcW")
    if tc_w is None:
        tc_w = OxmlElement("w:tcW")
        tc_pr.append(tc_w)
    tc_w.set(qn("w:w"), str(int(width_inches * 1440)))
    tc_w.set(qn("w:type"), "dxa")


def set_table_geometry(table, widths_inches, indent_inches=0.0):
    table.autofit = False
    tbl = table._tbl
    tbl_pr = tbl.tblPr
    tbl_w = tbl_pr.first_child_found_in("w:tblW")
    if tbl_w is None:
        tbl_w = OxmlElement("w:tblW")
        tbl_pr.append(tbl_w)
    tbl_w.set(qn("w:w"), str(int(sum(widths_inches) * 1440)))
    tbl_w.set(qn("w:type"), "dxa")

    tbl_ind = tbl_pr.first_child_found_in("w:tblInd")
    if tbl_ind is None:
        tbl_ind = OxmlElement("w:tblInd")
        tbl_pr.append(tbl_ind)
    tbl_ind.set(qn("w:w"), str(int(indent_inches * 1440)))
    tbl_ind.set(qn("w:type"), "dxa")

    tbl_grid = tbl.tblGrid
    for col in list(tbl_grid):
        tbl_grid.remove(col)
    for width in widths_inches:
        gc = OxmlElement("w:gridCol")
        gc.set(qn("w:w"), str(int(width * 1440)))
        tbl_grid.append(gc)

    for row in table.rows:
        for idx, cell in enumerate(row.cells):
            set_cell_width(cell, widths_inches[idx])
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER


def set_cell_text(cell, text, *, bold=False, align=WD_ALIGN_PARAGRAPH.LEFT, size=10.5):
    cell.text = ""
    p = cell.paragraphs[0]
    p.alignment = align
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.space_after = Pt(0)
    p.paragraph_format.line_spacing_rule = WD_LINE_SPACING.SINGLE
    run = p.add_run(text)
    set_run_font(run, size=size, bold=bold)


def add_bullet(doc, text, level=0):
    p = doc.add_paragraph(style="List Bullet")
    if level:
        p.paragraph_format.left_indent = Inches(0.25 * level)
    run = p.add_run(text)
    set_run_font(run)
    set_paragraph_format(p, before=0, after=4, line=1.18, align=WD_ALIGN_PARAGRAPH.JUSTIFY)
    return p


def add_number(doc, text):
    p = doc.add_paragraph(style="List Number")
    run = p.add_run(text)
    set_run_font(run)
    set_paragraph_format(p, before=0, after=4, line=1.18, align=WD_ALIGN_PARAGRAPH.JUSTIFY)
    return p


def add_heading(doc, text, level=1):
    p = doc.add_paragraph(style=f"Heading {level}")
    run = p.add_run(text)
    if level == 1:
        set_run_font(run, size=16, bold=False, color="2E74B5")
        set_paragraph_format(p, before=18, after=10, line=1.15, align=WD_ALIGN_PARAGRAPH.LEFT)
    elif level == 2:
        set_run_font(run, size=13, bold=False, color="2E74B5")
        set_paragraph_format(p, before=12, after=6, line=1.15, align=WD_ALIGN_PARAGRAPH.LEFT)
    else:
        set_run_font(run, size=12, bold=False, color="1F4D78")
        set_paragraph_format(p, before=8, after=4, line=1.15, align=WD_ALIGN_PARAGRAPH.LEFT)
    return p


def add_body(doc, text, *, align=WD_ALIGN_PARAGRAPH.JUSTIFY, after=8):
    p = doc.add_paragraph()
    run = p.add_run(text)
    set_run_font(run)
    set_paragraph_format(p, before=0, after=after, line=1.33, align=align)
    return p


def add_center_line(doc, text, *, size=14, bold=False, after=3):
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.space_after = Pt(after)
    p.paragraph_format.line_spacing_rule = WD_LINE_SPACING.SINGLE
    run = p.add_run(text)
    set_run_font(run, size=size, bold=bold)
    return p


def set_style_defaults(doc):
    normal = doc.styles["Normal"]
    normal.font.name = "Calibri"
    normal._element.rPr.rFonts.set(qn("w:eastAsia"), "Calibri")
    normal.font.size = Pt(11)
    normal.paragraph_format.space_before = Pt(0)
    normal.paragraph_format.space_after = Pt(8)
    normal.paragraph_format.line_spacing_rule = WD_LINE_SPACING.MULTIPLE
    normal.paragraph_format.line_spacing = 1.33
    normal.paragraph_format.alignment = WD_ALIGN_PARAGRAPH.JUSTIFY

    h1 = doc.styles["Heading 1"]
    h1.font.name = "Calibri"
    h1._element.rPr.rFonts.set(qn("w:eastAsia"), "Calibri")
    h1.font.size = Pt(16)
    h1.font.color.rgb = RGBColor.from_string("2E74B5")
    h1.paragraph_format.space_before = Pt(18)
    h1.paragraph_format.space_after = Pt(10)

    h2 = doc.styles["Heading 2"]
    h2.font.name = "Calibri"
    h2._element.rPr.rFonts.set(qn("w:eastAsia"), "Calibri")
    h2.font.size = Pt(13)
    h2.font.color.rgb = RGBColor.from_string("2E74B5")
    h2.paragraph_format.space_before = Pt(12)
    h2.paragraph_format.space_after = Pt(6)

    h3 = doc.styles["Heading 3"]
    h3.font.name = "Calibri"
    h3._element.rPr.rFonts.set(qn("w:eastAsia"), "Calibri")
    h3.font.size = Pt(12)
    h3.font.color.rgb = RGBColor.from_string("1F4D78")
    h3.paragraph_format.space_before = Pt(8)
    h3.paragraph_format.space_after = Pt(4)


def create_document():
    doc = Document()
    sec = doc.sections[0]
    sec.page_width = Inches(8.5)
    sec.page_height = Inches(11)
    sec.top_margin = Inches(1)
    sec.bottom_margin = Inches(1)
    sec.left_margin = Inches(1)
    sec.right_margin = Inches(1)
    sec.header_distance = Inches(0.492)
    sec.footer_distance = Inches(0.492)

    set_style_defaults(doc)
    doc.core_properties.title = "DuriCare Proposal"
    doc.core_properties.author = "Codex"

    # Cover page
    add_center_line(doc, "ĐỀ CƯƠNG LUẬN VĂN TỐT NGHIỆP", size=16, bold=False, after=0)
    add_center_line(doc, "THIẾT KẾ VÀ PHÁT TRIỂN HỆ THỐNG HỖ TRỢ", size=18, bold=False, after=0)
    add_center_line(doc, "RA QUYẾT ĐỊNH QUẢN LÝ VƯỜN SẦU RIÊNG", size=18, bold=False, after=0)
    add_center_line(doc, "QUY MÔ HỘ GIA ĐÌNH DỰA TRÊN IoT VÀ AI AGENT", size=18, bold=False, after=8)
    add_center_line(
        doc,
        "DuriCare: Design and Development of an IoT-based AI Agent Decision Support System for Small-scale Durian Farm Management",
        size=12,
        bold=False,
        after=8,
    )
    add_center_line(doc, "Thời gian thực hiện: 3 tháng (12 tuần)", size=11, after=2)
    add_center_line(doc, "Lĩnh vực: Kỹ thuật phần mềm - Hệ thống IoT tích hợp AI", size=11, after=2)
    add_center_line(doc, "Sinh viên thực hiện: Nguyễn Trần Quang Long", size=11, after=2)

    doc.add_paragraph().add_run("")
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_before = Pt(6)
    p.paragraph_format.space_after = Pt(0)
    r = p.add_run("2026")
    set_run_font(r, size=11)

    doc.add_page_break()

    # Contents
    add_heading(doc, "Mục lục", level=1)
    for item in [
        "1. Lý do chọn đề tài",
        "2. Mục tiêu nghiên cứu",
        "3. Đối tượng và phạm vi nghiên cứu",
        "4. Kiến trúc hệ thống tổng quan",
        "5. Công trình liên quan và đóng góp của đề tài",
        "6. Phương pháp thực hiện và đánh giá",
        "7. Kế hoạch thực hiện (12 tuần)",
        "8. Bố cục luận văn dự kiến",
        "9. Rủi ro và biện pháp giảm thiểu",
    ]:
        add_bullet(doc, item)

    doc.add_page_break()

    # Section 1
    add_heading(doc, "1. Lý do chọn đề tài", level=1)
    add_body(
        doc,
        "Sầu riêng là cây trồng có giá trị kinh tế cao nhưng đòi hỏi việc theo dõi độ ẩm đất, nhiệt độ, "
        "độ ẩm không khí và lịch chăm sóc rất chặt chẽ. Với các hộ gia đình hoặc trang trại quy mô nhỏ, "
        "quyết định tưới tiêu và ghi nhận chăm sóc thường vẫn dựa vào kinh nghiệm thủ công, dẫn tới độ trễ "
        "phản ứng, khó theo dõi lịch sử và dễ bỏ lỡ các dấu hiệu bất thường."
    )
    add_body(
        doc,
        "Trong thực tế, nhiều hệ thống IoT nông nghiệp hiện nay mới dừng ở mức hiển thị số liệu cảm biến hoặc "
        "cảnh báo ngưỡng đơn lẻ. Cách tiếp cận này hữu ích cho giám sát, nhưng chưa đủ để hỗ trợ người trồng "
        "hiểu rõ ngữ cảnh vận hành của từng khu vực, từng giai đoạn sinh trưởng và từng loại sự kiện chăm sóc."
    )
    add_body(
        doc,
        "Đề tài DuriCare được lựa chọn nhằm xây dựng một nền tảng vừa thu thập và lưu trữ dữ liệu cảm biến "
        "từ thiết bị IoT, vừa tổ chức dữ liệu nông trại theo cấu trúc Farm - Zone - Tree - Sensor, và mở đường "
        "cho lớp hỗ trợ ra quyết định bằng AI Agent ở giai đoạn phát triển tiếp theo. Cách tiếp cận này phù hợp "
        "với hướng nghiên cứu kỹ thuật phần mềm, tập trung vào kiến trúc hệ thống, dữ liệu, quy trình và khả năng mở rộng."
    )

    # Section 2
    add_heading(doc, "2. Mục tiêu nghiên cứu", level=1)
    add_body(doc, "Mục tiêu tổng quát của đề tài là xây dựng một hệ thống hỗ trợ quản lý vườn sầu riêng quy mô hộ gia đình, có khả năng thu thập dữ liệu cảm biến theo thời gian thực, lưu trữ có cấu trúc, phát hiện bất thường cơ bản và cung cấp nền tảng để sinh khuyến nghị chăm sóc trong tương lai.")
    add_body(doc, "Các mục tiêu cụ thể gồm:")
    add_bullet(doc, "Thiết kế và triển khai thiết bị IoT sử dụng ESP32 để đo nhiệt độ, độ ẩm không khí và độ ẩm đất, sau đó gửi dữ liệu qua MQTT.")
    add_bullet(doc, "Xây dựng backend Spring Boot để tiếp nhận MQTT, chuẩn hóa dữ liệu và lưu các bản ghi cảm biến vào cơ sở dữ liệu quan hệ.")
    add_bullet(doc, "Mô hình hóa dữ liệu quản lý nông trại với các thực thể Farm, Zone, Tree, Sensor, SensorReading, CareLog và Alert.")
    add_bullet(doc, "Thiết kế cơ chế cảnh báo ngưỡng ban đầu dựa trên ngưỡng độ ẩm đất theo giai đoạn sinh trưởng để hỗ trợ giám sát an toàn tối thiểu.")
    add_bullet(doc, "Chuẩn bị nền tảng cho lớp AI Agent có khả năng truy xuất dữ liệu, giải thích tình trạng và đưa ra gợi ý chăm sóc ở mức hỗ trợ, không tự động điều khiển thiết bị.")

    # Section 3
    add_heading(doc, "3. Đối tượng và phạm vi nghiên cứu", level=1)
    add_heading(doc, "3.1. Đối tượng nghiên cứu", level=2)
    add_body(
        doc,
        "Đối tượng nghiên cứu là quy trình thu thập dữ liệu cảm biến, lưu trữ lịch sử, theo dõi trạng thái khu vực trồng và hỗ trợ ra quyết định chăm sóc cho vườn sầu riêng quy mô nhỏ."
    )
    add_heading(doc, "3.2. Phạm vi thực hiện", level=2)
    scope = doc.add_table(rows=1, cols=2)
    scope.style = "Table Grid"
    scope.alignment = WD_TABLE_ALIGNMENT.CENTER
    set_table_geometry(scope, [3.25, 3.25], indent_inches=0.0)
    set_cell_text(scope.rows[0].cells[0], "Phạm vi thực hiện", bold=True, align=WD_ALIGN_PARAGRAPH.CENTER)
    set_cell_text(scope.rows[0].cells[1], "Phạm vi không thực hiện", bold=True, align=WD_ALIGN_PARAGRAPH.CENTER)
    shade_cell(scope.rows[0].cells[0], "F4F6F9")
    shade_cell(scope.rows[0].cells[1], "F4F6F9")
    scope_rows = [
        (
            "ESP32 đọc dữ liệu độ ẩm đất, nhiệt độ và độ ẩm không khí; truyền dữ liệu qua MQTT tới backend.",
            "Điều khiển vật lý bơm nước, van tưới hoặc các cơ cấu chấp hành khác.",
        ),
        (
            "Backend quản lý Farm, Zone, Tree, Sensor, SensorReading, CareLog và Alert; lưu lịch sử cảm biến và nhật ký chăm sóc.",
            "Huấn luyện lại mô hình ngôn ngữ lớn hoặc fine-tune LLM.",
        ),
        (
            "Cảnh báo ngưỡng cơ bản theo quy tắc, là baseline để so sánh với gợi ý từ lớp AI trong tương lai.",
            "Triển khai đa agent phức tạp hoặc hệ thống drone/camera AI.",
        ),
        (
            "Frontend dashboard hiển thị dữ liệu theo khu vực, trạng thái cảm biến và lịch sử sự kiện.",
            "Mở rộng hệ thống sang nhiều trang trại liên vùng hoặc mạng cảm biến diện rộng.",
        ),
    ]
    for left, right in scope_rows:
        row = scope.add_row().cells
        set_cell_text(row[0], left, align=WD_ALIGN_PARAGRAPH.LEFT, size=10)
        set_cell_text(row[1], right, align=WD_ALIGN_PARAGRAPH.LEFT, size=10)
        row[0].vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.TOP
        row[1].vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.TOP

    # Section 4
    add_heading(doc, "4. Kiến trúc hệ thống tổng quan", level=1)
    add_body(
        doc,
        "Hệ thống DuriCare được định hướng theo kiến trúc nhiều lớp, trong đó thiết bị IoT chỉ chịu trách nhiệm thu thập dữ liệu, backend xử lý chuẩn hóa và lưu trữ, còn lớp phân tích và hỗ trợ ra quyết định sẽ tận dụng dữ liệu lịch sử cùng tri thức miền để sinh khuyến nghị."
    )
    add_heading(doc, "4.1. Luồng dữ liệu thiết bị IoT", level=2)
    add_body(
        doc,
        "Thiết bị ESP32 đọc dữ liệu từ cảm biến DHT22 và cảm biến độ ẩm đất, sau đó đóng gói thành một gói JSON duy nhất gồm zone, temperature, humidity, soil_moisture và timestamp. Dữ liệu được publish lên MQTT broker theo topic dạng durian/<zone>/sensors để backend có thể subscribe theo mẫu wildcard."
    )
    add_body(
        doc,
        "Để tiết kiệm năng lượng, firmware có thể vận hành theo chu kỳ thức dậy - đo - gửi - ngủ sâu, phù hợp với kịch bản triển khai ngoài thực địa hoặc trên nguồn pin/solar."
    )
    add_heading(doc, "4.2. Lớp backend và mô hình dữ liệu", level=2)
    add_body(
        doc,
        "Backend sử dụng Spring Boot, JPA và MQTT client để tiếp nhận dữ liệu từ broker, parse payload thành SensorRequest rồi chuyển xuống SensorIngestService. Dữ liệu chỉ được ghi nhận khi zone đã được đăng ký và cảm biến tương ứng tồn tại trong cơ sở dữ liệu."
    )
    add_body(
        doc,
        "Mô hình dữ liệu được tổ chức theo hướng thực thể hóa rõ ràng: Farm chứa nhiều Zone; Zone chứa Tree và Sensor; Sensor có nhiều SensorReading; CareLog ghi nhận các hành động chăm sóc; Alert lưu các sự kiện bất thường hoặc khuyến nghị cần chú ý. Cấu trúc này giúp mở rộng báo cáo, truy xuất lịch sử và phân tích theo khu vực một cách tự nhiên."
    )
    add_heading(doc, "4.3. Lớp cảnh báo và hỗ trợ ra quyết định", level=2)
    add_body(
        doc,
        "Phần cảnh báo ban đầu được xây dựng theo hướng rule-based. Ngưỡng độ ẩm đất có thể được đối chiếu với giai đoạn sinh trưởng của cây để xác định tình trạng cần tưới, cần theo dõi hay đang ở mức phù hợp. Đây là baseline quan trọng để đảm bảo hệ thống có giá trị sử dụng ngay cả khi lớp AI chưa hoàn thiện."
    )
    add_body(
        doc,
        "Ở giai đoạn mở rộng, AI Agent có thể truy xuất dữ liệu cảm biến, lịch sử chăm sóc và tri thức kỹ thuật canh tác để sinh khuyến nghị có giải thích. Cách tiếp cận này giúp người dùng không chỉ nhìn thấy số liệu mà còn hiểu tại sao hệ thống đưa ra gợi ý."
    )
    add_heading(doc, "4.4. Lớp trình bày và mở rộng AI", level=2)
    add_body(
        doc,
        "Lớp trình bày dự kiến là dashboard web phục vụ theo dõi realtime, xem chi tiết từng zone, tra cứu lịch sử cảm biến và nhận thông báo cảnh báo. Khi kết hợp thêm AI Agent, giao diện có thể bổ sung các tính năng hỏi đáp tự nhiên, tóm tắt tình trạng buổi sáng và gợi ý hành động ưu tiên."
    )

    # Section 5
    add_heading(doc, "5. Công trình liên quan và đóng góp của đề tài", level=1)
    add_body(
        doc,
        "Các hệ thống IoT nông nghiệp phổ biến thường tập trung vào thu thập dữ liệu, biểu diễn biểu đồ và phát cảnh báo theo ngưỡng cố định. Một số hướng nghiên cứu khác bổ sung chatbot, nhưng phần lớn vẫn chưa thể hiện rõ lớp suy luận theo ngữ cảnh, lịch sử và giai đoạn sinh trưởng."
    )
    add_body(
        doc,
        "Đóng góp chính của đề tài là kết hợp chặt chẽ giữa thu thập dữ liệu IoT, mô hình dữ liệu nông trại, cảnh báo baseline và nền tảng AI Agent. Theo đó, hệ thống không chỉ là công cụ giám sát mà còn tiến gần hơn tới một trợ lý hỗ trợ ra quyết định cho người trồng sầu riêng quy mô nhỏ."
    )
    add_bullet(doc, "Tổ chức lại dữ liệu nông trại theo mô hình miền rõ ràng, thay vì chỉ lưu chuỗi cảm biến rời rạc.")
    add_bullet(doc, "Tạo baseline cảnh báo ngưỡng để có thể đánh giá giá trị gia tăng của lớp AI trong tương lai.")
    add_bullet(doc, "Thiết kế hệ thống theo hướng mở, thuận lợi cho việc tích hợp weather API, notification service và AI Agent.")

    # Section 6
    add_heading(doc, "6. Phương pháp thực hiện và đánh giá", level=1)
    add_body(
        doc,
        "Đề tài được thực hiện theo phương pháp phát triển lặp - tăng dần. Trước hết, hệ thống thu thập dữ liệu và lưu trữ phải hoạt động ổn định. Sau đó mới mở rộng sang cảnh báo, dashboard và các lớp phân tích nâng cao."
    )
    add_heading(doc, "6.1. Phương pháp phát triển", level=2)
    add_number(doc, "Khảo sát yêu cầu và xác định bài toán trọng tâm của hộ gia đình trồng sầu riêng.")
    add_number(doc, "Thiết kế kiến trúc thiết bị, broker, backend, cơ sở dữ liệu và giao diện người dùng.")
    add_number(doc, "Triển khai firmware ESP32 và backend ingest, đảm bảo dữ liệu đi xuyên suốt từ thiết bị đến database.")
    add_number(doc, "Xây dựng chức năng cảnh báo, truy xuất lịch sử và các màn hình theo dõi cơ bản.")
    add_number(doc, "Mở rộng sang lớp AI Agent và đánh giá khả năng hỗ trợ ra quyết định trên dữ liệu thực tế.")
    add_heading(doc, "6.2. Chỉ số đánh giá", level=2)
    add_bullet(doc, "Tỷ lệ ghi nhận dữ liệu thành công từ thiết bị lên backend.")
    add_bullet(doc, "Độ trễ từ khi thiết bị gửi tới khi dữ liệu được lưu vào cơ sở dữ liệu.")
    add_bullet(doc, "Tính chính xác và tính hữu ích của cảnh báo baseline theo ngưỡng.")
    add_bullet(doc, "Mức độ rõ ràng của khuyến nghị và giải thích nếu lớp AI Agent được triển khai trong giai đoạn cuối.")
    add_bullet(doc, "Phản hồi của người dùng về khả năng tra cứu dữ liệu và theo dõi tình trạng vườn.")

    # Section 7
    add_heading(doc, "7. Kế hoạch thực hiện (12 tuần)", level=1)
    plan = doc.add_table(rows=1, cols=3)
    plan.style = "Table Grid"
    plan.alignment = WD_TABLE_ALIGNMENT.CENTER
    set_table_geometry(plan, [1.0, 3.65, 1.85], indent_inches=0.0)
    for idx, txt in enumerate(["Tuần", "Nội dung", "Kết quả / Sản phẩm"]):
        set_cell_text(plan.rows[0].cells[idx], txt, bold=True, align=WD_ALIGN_PARAGRAPH.CENTER, size=10)
        shade_cell(plan.rows[0].cells[idx], "F4F6F9")
    rows = [
        ("1-2", "Khảo sát yêu cầu, đọc lại mã nguồn hiện có, chốt phạm vi và chuẩn hóa kiến trúc Farm/Zone/Sensor/Reading.", "Tài liệu phân tích và thiết kế sơ bộ; danh mục thực thể; sơ đồ luồng dữ liệu."),
        ("3-4", "Hoàn thiện firmware ESP32 và luồng MQTT; chuẩn hóa payload; kiểm tra kết nối thiết bị - broker - backend.", "Dữ liệu cảm biến được gửi ổn định và ghi nhận được ở backend."),
        ("5-6", "Triển khai backend ingestion, repository, lưu trữ sensor reading và các màn hình quản lý dữ liệu cơ bản.", "Hệ thống lưu trữ lịch sử cảm biến hoạt động end-to-end."),
        ("7-8", "Xây dựng cảnh báo baseline, tích hợp lịch sử chăm sóc và chuẩn bị nền cho lớp phân tích nâng cao.", "Chức năng cảnh báo và nhật ký chăm sóc cơ bản."),
        ("9-10", "Thiết kế dashboard, hoàn thiện thống kê, tối ưu giao diện và kiểm thử luồng sử dụng thực tế.", "Giao diện theo dõi và báo cáo ổn định."),
        ("11-12", "Tổng hợp kết quả, hoàn thiện đề cương/luận văn, chuẩn bị demo và xử lý các lỗi còn lại.", "Bản hoàn chỉnh của đồ án và tài liệu thuyết trình."),
    ]
    for week, content, result in rows:
        row = plan.add_row().cells
        set_cell_text(row[0], week, align=WD_ALIGN_PARAGRAPH.CENTER, size=10)
        set_cell_text(row[1], content, size=10)
        set_cell_text(row[2], result, size=10)
        row[0].vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.TOP
        row[1].vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.TOP
        row[2].vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.TOP

    # Section 8
    add_heading(doc, "8. Bố cục luận văn dự kiến", level=1)
    add_body(doc, "Luận văn dự kiến gồm 5 chương chính và phần kết luận:")
    add_bullet(doc, "Chương 1 - Giới thiệu: lý do chọn đề tài, mục tiêu, phạm vi và đóng góp.")
    add_bullet(doc, "Chương 2 - Cơ sở lý thuyết: IoT nông nghiệp, MQTT, Spring Boot, cơ sở dữ liệu quan hệ và AI Agent.")
    add_bullet(doc, "Chương 3 - Phân tích và thiết kế: yêu cầu hệ thống, kiến trúc, mô hình dữ liệu, luồng xử lý và cảnh báo.")
    add_bullet(doc, "Chương 4 - Cài đặt và triển khai: firmware, backend, cơ sở dữ liệu, dashboard và các thành phần tích hợp.")
    add_bullet(doc, "Chương 5 - Đánh giá: kiểm thử hệ thống, đánh giá baseline cảnh báo, phân tích kết quả và hạn chế.")
    add_bullet(doc, "Kết luận và hướng phát triển: tổng hợp giá trị của hệ thống và các hướng mở rộng sau đồ án.")

    # Section 9
    add_heading(doc, "9. Rủi ro và biện pháp giảm thiểu", level=1)
    add_bullet(doc, "Rủi ro phần cứng IoT không ổn định hoặc sai lệch cảm biến: kiểm thử sớm, hiệu chỉnh cảm biến và dùng chu kỳ đo ngắn để kiểm tra nhanh.")
    add_bullet(doc, "Rủi ro kết nối MQTT hoặc môi trường mạng không ổn định: có cơ chế tự kết nối lại và ghi log rõ ràng ở backend.")
    add_bullet(doc, "Rủi ro dữ liệu lịch sử chưa đủ dài để suy luận xu hướng: bắt đầu thu thập sớm và song song xây dựng cơ chế lưu trữ chuẩn.")
    add_bullet(doc, "Rủi ro lớp AI Agent vượt quá phạm vi thời gian đồ án: ưu tiên hoàn thiện ingestion, cảnh báo và dashboard trước, sau đó chỉ mở rộng AI ở mức hỗ trợ.")
    add_bullet(doc, "Rủi ro tích hợp nhiều thành phần vào cuối kỳ: viết và kiểm thử theo từng lớp ngay từ đầu, tránh dồn toàn bộ vào giai đoạn cuối.")

    add_heading(doc, "Kết luận", level=1)
    add_body(
        doc,
        "Đề cương này định hướng DuriCare như một hệ thống IoT hỗ trợ quản lý vườn sầu riêng có cấu trúc rõ ràng, tập trung vào thu thập dữ liệu, lưu trữ lịch sử, cảnh báo baseline và nền tảng cho trợ lý AI. Cách tiếp cận này phù hợp với mục tiêu đồ án kỹ thuật phần mềm, đồng thời vẫn đủ mở để phát triển thêm các chức năng phân tích thông minh ở giai đoạn sau."
    )

    return doc


def main():
    doc = create_document()
    OUT_PATH.parent.mkdir(parents=True, exist_ok=True)
    doc.save(OUT_PATH)
    print(str(OUT_PATH))


if __name__ == "__main__":
    main()
