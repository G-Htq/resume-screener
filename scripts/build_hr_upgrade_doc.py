from __future__ import annotations

import re
import sys
from pathlib import Path

from docx import Document
from docx.enum.section import WD_ORIENT, WD_SECTION
from docx.enum.table import WD_CELL_VERTICAL_ALIGNMENT, WD_TABLE_ALIGNMENT
from docx.enum.text import WD_ALIGN_PARAGRAPH
from docx.oxml import OxmlElement
from docx.oxml.ns import qn
from docx.shared import Inches, Pt, RGBColor


ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "docs" / "智能人事系统升级改造方案.md"
OUTPUT = ROOT / "docs" / "智能人事系统升级改造方案.docx"

BLUE = "2E74B5"
DARK_BLUE = "1F4D78"
INK = "243444"
MUTED = "667085"
HEADER_FILL = "E8EEF5"
LIGHT_FILL = "F4F6F9"
WHITE = "FFFFFF"
GRID = "B8C2CC"


FIELD_LABELS = {
    "id": "主键", "tenantId": "租户ID", "createdAt": "创建时间", "updatedAt": "更新时间",
    "createdBy": "创建人", "deptCode": "部门编码", "deptName": "部门名称", "parentId": "上级ID",
    "managerId": "负责人ID", "status": "状态", "messageUid": "邮件UID", "messageSubject": "邮件主题",
    "sender": "发件人", "attachmentName": "附件名称", "messageDate": "邮件时间", "resumeId": "简历ID",
    "importStatus": "导入状态", "failReason": "失败原因", "provider": "模型提供商", "autoScreen": "自动筛选",
    "parseAttempts": "解析次数", "nextAttemptAt": "下次尝试时间", "parseStartedAt": "解析开始时间",
    "parseCompletedAt": "解析完成时间", "filePath": "文件路径", "resume": "简历", "plan": "招聘计划",
    "candidateName": "候选人姓名", "phone": "手机号", "email": "邮箱", "interviewRound": "面试轮次",
    "interviewTime": "面试时间", "interviewerId": "面试官ID", "interviewerName": "面试官姓名",
    "location": "地点", "result": "结果", "score": "评分", "comments": "评价/备注", "jobName": "岗位名称",
    "jobType": "岗位类型", "department": "部门", "minEducation": "最低学历", "preferredMajors": "偏好专业",
    "minWorkYears": "最低工作年限", "maxWorkYears": "最高工作年限", "preferredFields": "偏好领域",
    "mustHaveSkills": "必备技能", "niceToHaveSkills": "加分技能", "keywords": "关键词", "minAge": "最低年龄",
    "maxAge": "最高年龄", "remarks": "备注", "weightEducation": "学历权重", "weightExperience": "经验权重",
    "weightSkills": "技能权重", "weightOther": "其他权重", "manpowerPlanId": "编制计划ID",
    "active": "是否启用", "headcount": "人数", "urgency": "紧急程度", "year": "年份", "month": "月份",
    "positionName": "岗位名称", "currentCount": "现有人数", "gapCount": "缺口人数", "reason": "原因",
    "approvedBy": "审批人", "approvedAt": "审批时间", "interview": "面试", "salaryOffer": "Offer薪资",
    "benefits": "福利", "entryDate": "入职日期", "offerStatus": "Offer状态", "sentAt": "发送时间",
    "confirmedAt": "确认时间", "rejectedAt": "拒绝时间", "rejectReason": "拒绝原因", "planNo": "计划编号",
    "title": "标题", "jobDescription": "岗位描述", "requirements": "任职要求", "salaryMin": "最低薪资",
    "salaryMax": "最高薪资", "channel": "招聘渠道", "expectedDate": "期望到岗日期", "fileName": "文件名",
    "gender": "性别", "age": "年龄", "education": "学历", "school": "学校", "major": "专业",
    "workYears": "工作年限", "skills": "技能", "workExperiences": "工作经历", "selfEvaluation": "自我评价",
    "rawText": "原始文本", "dedupStatus": "去重状态", "intentPosition": "意向岗位",
    "intentAnalysis": "意向分析", "suggestedJobs": "推荐岗位", "duplicateOfId": "重复来源ID",
    "lifecycleStatus": "生命周期状态", "deletedAt": "删除时间", "deletedBy": "删除人", "deleteReason": "删除原因",
    "job": "岗位", "totalScore": "综合分", "recommendation": "推荐等级", "educationAnalysis": "学历分析",
    "experienceAnalysis": "经验分析", "skillsAnalysis": "技能分析", "matchedSkills": "匹配技能",
    "missingSkills": "缺失技能", "highlights": "亮点", "concerns": "风险顾虑", "summary": "总结",
    "llmProvider": "LLM提供商", "keywordMatch": "关键词命中", "keywordScore": "关键词分",
    "tenantCode": "租户编码", "tenantName": "租户名称", "contactPerson": "联系人", "contactEmail": "联系邮箱",
    "contactPhone": "联系电话", "username": "用户名", "passwordHash": "密码哈希", "realName": "真实姓名",
    "roleCode": "角色编码", "roleName": "角色名称", "description": "说明", "userId": "用户ID", "roleId": "角色ID",
    "connectorType": "连接器类型", "objectType": "对象类型", "externalId": "外部ID",
    "externalVersion": "外部版本", "contentHash": "内容哈希", "localType": "本地对象类型", "localId": "本地ID",
    "tombstone": "墓碑标记", "cursorValue": "游标值", "watermarkAt": "水位时间", "version": "版本",
    "taskType": "任务类型", "enabled": "是否启用", "intervalSeconds": "间隔秒数", "batchSize": "批量大小",
    "overlapSeconds": "重叠秒数", "nextRunAt": "下次运行", "lockedBy": "锁持有人", "lockedUntil": "锁截止",
    "triggerType": "触发类型", "progress": "进度", "attemptCount": "尝试次数", "maxAttempts": "最大尝试次数",
    "errorCode": "错误码", "errorMessage": "错误信息", "retryOfTaskId": "原任务ID", "retryReason": "重试原因",
    "nextRetryAt": "下次重试", "startedAt": "开始时间", "finishedAt": "结束时间", "traceId": "链路ID",
    "configKey": "配置键", "configValue": "配置值", "configType": "配置类型", "secret": "是否密钥",
}

MODULES = {
    "Department": "组织", "SysTenant": "租户", "SysUser": "用户", "SysRole": "权限", "SysUserRole": "权限",
    "ManpowerPlan": "编制", "RecruitmentPlan": "招聘计划", "JobRequirement": "岗位", "Resume": "简历",
    "ScreeningResult": "筛选", "Interview": "面试", "Offer": "Offer", "EmailImportLog": "邮件导入",
    "ExternalRecordMapping": "集成", "IntegrationCursor": "集成", "IntegrationSchedule": "集成",
    "IntegrationSyncTask": "集成", "ConfigEntity": "配置", "BaseTenantEntity": "公共字段",
}


def set_cell_shading(cell, fill: str) -> None:
    tc_pr = cell._tc.get_or_add_tcPr()
    shd = tc_pr.find(qn("w:shd"))
    if shd is None:
        shd = OxmlElement("w:shd")
        tc_pr.append(shd)
    shd.set(qn("w:fill"), fill)


def set_cell_margins(cell, top=80, start=120, bottom=80, end=120) -> None:
    tc_pr = cell._tc.get_or_add_tcPr()
    tc_mar = tc_pr.first_child_found_in("w:tcMar")
    if tc_mar is None:
        tc_mar = OxmlElement("w:tcMar")
        tc_pr.append(tc_mar)
    for tag, value in (("top", top), ("start", start), ("bottom", bottom), ("end", end)):
        node = tc_mar.find(qn(f"w:{tag}"))
        if node is None:
            node = OxmlElement(f"w:{tag}")
            tc_mar.append(node)
        node.set(qn("w:w"), str(value))
        node.set(qn("w:type"), "dxa")


def set_repeat_header(row) -> None:
    tr_pr = row._tr.get_or_add_trPr()
    header = OxmlElement("w:tblHeader")
    header.set(qn("w:val"), "true")
    tr_pr.append(header)


def set_table_geometry(table, widths_dxa: list[int], indent=120) -> None:
    table.autofit = False
    table.alignment = WD_TABLE_ALIGNMENT.LEFT
    tbl_pr = table._tbl.tblPr
    tbl_w = tbl_pr.first_child_found_in("w:tblW")
    if tbl_w is None:
        tbl_w = OxmlElement("w:tblW")
        tbl_pr.append(tbl_w)
    tbl_w.set(qn("w:w"), str(sum(widths_dxa)))
    tbl_w.set(qn("w:type"), "dxa")
    tbl_ind = tbl_pr.first_child_found_in("w:tblInd")
    if tbl_ind is None:
        tbl_ind = OxmlElement("w:tblInd")
        tbl_pr.append(tbl_ind)
    tbl_ind.set(qn("w:w"), str(indent))
    tbl_ind.set(qn("w:type"), "dxa")
    grid = table._tbl.tblGrid
    for child in list(grid):
        grid.remove(child)
    for width in widths_dxa:
        col = OxmlElement("w:gridCol")
        col.set(qn("w:w"), str(width))
        grid.append(col)
    for row in table.rows:
        for idx, cell in enumerate(row.cells):
            width = widths_dxa[min(idx, len(widths_dxa) - 1)]
            tc_pr = cell._tc.get_or_add_tcPr()
            tc_w = tc_pr.first_child_found_in("w:tcW")
            if tc_w is None:
                tc_w = OxmlElement("w:tcW")
                tc_pr.append(tc_w)
            tc_w.set(qn("w:w"), str(width))
            tc_w.set(qn("w:type"), "dxa")
            cell.width = Inches(width / 1440)
            set_cell_margins(cell)


def font_run(run, size=11, bold=None, color=INK, italic=None, latin="Calibri", east="Microsoft YaHei") -> None:
    run.font.name = latin
    run._element.get_or_add_rPr().rFonts.set(qn("w:eastAsia"), east)
    run._element.rPr.rFonts.set(qn("w:ascii"), latin)
    run._element.rPr.rFonts.set(qn("w:hAnsi"), latin)
    run.font.size = Pt(size)
    run.font.color.rgb = RGBColor.from_string(color)
    if bold is not None:
        run.bold = bold
    if italic is not None:
        run.italic = italic


def add_page_number(paragraph) -> None:
    paragraph.alignment = WD_ALIGN_PARAGRAPH.RIGHT
    run = paragraph.add_run("第 ")
    font_run(run, size=9, color=MUTED)
    fld = OxmlElement("w:fldSimple")
    fld.set(qn("w:instr"), "PAGE")
    paragraph._p.append(fld)
    run = paragraph.add_run(" 页")
    font_run(run, size=9, color=MUTED)


def apply_section(section, landscape=False) -> None:
    if landscape:
        section.orientation = WD_ORIENT.LANDSCAPE
        section.page_width = Inches(11)
        section.page_height = Inches(8.5)
    else:
        section.orientation = WD_ORIENT.PORTRAIT
        section.page_width = Inches(8.5)
        section.page_height = Inches(11)
    section.top_margin = Inches(1)
    section.bottom_margin = Inches(1)
    section.left_margin = Inches(1)
    section.right_margin = Inches(1)
    section.header_distance = Inches(0.492)
    section.footer_distance = Inches(0.492)
    header = section.header
    header.is_linked_to_previous = False
    p = header.paragraphs[0]
    p.alignment = WD_ALIGN_PARAGRAPH.LEFT
    p.text = ""
    font_run(p.add_run("智能人事系统｜升级改造方案"), size=9, bold=True, color=MUTED)
    footer = section.footer
    footer.is_linked_to_previous = False
    p = footer.paragraphs[0]
    p.text = ""
    add_page_number(p)


def configure_styles(doc: Document) -> None:
    section = doc.sections[0]
    apply_section(section)
    styles = doc.styles
    normal = styles["Normal"]
    normal.font.name = "Calibri"
    normal._element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
    normal.font.size = Pt(11)
    normal.font.color.rgb = RGBColor.from_string(INK)
    normal.paragraph_format.space_before = Pt(0)
    normal.paragraph_format.space_after = Pt(6)
    normal.paragraph_format.line_spacing = 1.25
    for name, size, color, before, after in (
        ("Heading 1", 16, BLUE, 18, 10),
        ("Heading 2", 13, BLUE, 14, 7),
        ("Heading 3", 12, DARK_BLUE, 10, 5),
    ):
        style = styles[name]
        style.font.name = "Calibri"
        style._element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
        style.font.size = Pt(size)
        style.font.bold = True
        style.font.color.rgb = RGBColor.from_string(color)
        style.paragraph_format.space_before = Pt(before)
        style.paragraph_format.space_after = Pt(after)
        style.paragraph_format.keep_with_next = True
    for name in ("List Bullet", "List Number"):
        style = styles[name]
        style.font.name = "Calibri"
        style._element.rPr.rFonts.set(qn("w:eastAsia"), "Microsoft YaHei")
        style.font.size = Pt(11)
        style.paragraph_format.left_indent = Inches(0.375)
        style.paragraph_format.first_line_indent = Inches(-0.188)
        style.paragraph_format.space_after = Pt(4)
        style.paragraph_format.line_spacing = 1.25


def add_cover(doc: Document) -> None:
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(112)
    p.paragraph_format.space_after = Pt(18)
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    font_run(p.add_run("升级设计报告"), size=11, bold=True, color=BLUE)
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after = Pt(10)
    font_run(p.add_run("智能人事系统升级改造方案"), size=30, bold=True, color=DARK_BLUE)
    p = doc.add_paragraph()
    p.alignment = WD_ALIGN_PARAGRAPH.CENTER
    p.paragraph_format.space_after = Pt(42)
    font_run(p.add_run("基于现有系统的产品、数据、流程与集成实施设计"), size=14, color=MUTED)
    meta = [
        "系统原名：resume-screener / AI简历筛选系统",
        "正式名称：智能人事系统",
        "版本：V1.0",
        "编制日期：2026-07-25",
        "适用：产品、研发、数据、测试、简道云、钉钉与运维团队",
    ]
    for item in meta:
        p = doc.add_paragraph()
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_after = Pt(7)
        font_run(p.add_run(item), size=10.5, color=INK)
    doc.add_page_break()


def add_static_toc(doc: Document, headings: list[str]) -> None:
    doc.add_heading("目录", level=1)
    for idx, heading in enumerate(headings, 1):
        p = doc.add_paragraph(style="List Number")
        font_run(p.add_run(heading), size=10.5, color=INK)
    doc.add_page_break()


def parse_inline(paragraph, text: str, size=11, color=INK) -> None:
    parts = re.split(r"(`[^`]+`|\*\*[^*]+\*\*)", text)
    for part in parts:
        if not part:
            continue
        if part.startswith("`") and part.endswith("`"):
            run = paragraph.add_run(part[1:-1])
            font_run(run, size=max(size - 0.5, 7), color=DARK_BLUE, latin="Consolas", east="Microsoft YaHei")
        elif part.startswith("**") and part.endswith("**"):
            run = paragraph.add_run(part[2:-2])
            font_run(run, size=size, bold=True, color=color)
        else:
            run = paragraph.add_run(part)
            font_run(run, size=size, color=color)


def column_widths(headers: list[str], total=9360) -> list[int]:
    weights = []
    for h in headers:
        short = len(h.replace(" ", ""))
        if any(k in h for k in ("说明", "规则", "处理", "字段", "能力", "用途", "口径", "缺口", "异常", "备注")):
            weights.append(1.55)
        elif short <= 3 or any(k in h for k in ("状态", "类型", "方向", "必填", "方法", "阶段")):
            weights.append(0.75)
        else:
            weights.append(1.0)
    unit = total / sum(weights)
    widths = [int(unit * w) for w in weights]
    widths[-1] += total - sum(widths)
    return widths


def add_table(doc: Document, rows: list[list[str]], total=9360, font_size=None) -> None:
    if not rows:
        return
    cols = max(len(r) for r in rows)
    rows = [r + [""] * (cols - len(r)) for r in rows]
    table = doc.add_table(rows=0, cols=cols)
    table.style = "Table Grid"
    header = table.add_row()
    set_repeat_header(header)
    for idx, text in enumerate(rows[0]):
        cell = header.cells[idx]
        cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
        set_cell_shading(cell, HEADER_FILL)
        p = cell.paragraphs[0]
        p.alignment = WD_ALIGN_PARAGRAPH.CENTER
        p.paragraph_format.space_after = Pt(0)
        parse_inline(p, text, size=font_size or (7 if cols >= 8 else 8), color=DARK_BLUE)
        for run in p.runs:
            run.bold = True
    for ridx, data in enumerate(rows[1:], 1):
        row = table.add_row()
        for idx, text in enumerate(data):
            cell = row.cells[idx]
            cell.vertical_alignment = WD_CELL_VERTICAL_ALIGNMENT.CENTER
            if ridx % 2 == 0:
                set_cell_shading(cell, "FAFBFC")
            p = cell.paragraphs[0]
            p.paragraph_format.space_before = Pt(0)
            p.paragraph_format.space_after = Pt(0)
            p.paragraph_format.line_spacing = 1.1
            p.alignment = WD_ALIGN_PARAGRAPH.CENTER if len(text) <= 12 and "说明" not in rows[0][idx] else WD_ALIGN_PARAGRAPH.LEFT
            parse_inline(p, text, size=font_size or (6.5 if cols >= 8 else 7.5), color=INK)
    set_table_geometry(table, column_widths(rows[0], total), indent=120)
    p = doc.add_paragraph()
    p.paragraph_format.space_before = Pt(0)
    p.paragraph_format.space_after = Pt(3)


def java_inventory() -> list[list[str]]:
    roots = [
        ROOT / "src/main/java/com/hr/screener/entity",
        ROOT / "src/main/java/com/hr/screener/integration/model",
        ROOT / "src/main/java/com/hr/screener/config/ConfigEntity.java",
        ROOT / "src/main/java/com/hr/screener/tenant/BaseTenantEntity.java",
    ]
    files: list[Path] = []
    for root in roots:
        files.extend(sorted(root.glob("*.java")) if root.is_dir() else [root])
    output = [["模块/表", "字段名称/编码", "类型", "必填/可改", "来源/使用场景", "关联与同步", "本地/属性", "问题与升级建议"]]
    for path in files:
        text = path.read_text(encoding="utf-8")
        if "@Entity" not in text and path.name != "BaseTenantEntity.java":
            continue
        cls = path.stem
        table_m = re.search(r'@Table\(name\s*=\s*"([^"]+)', text)
        table = table_m.group(1) if table_m else "继承公共字段"
        module = MODULES.get(cls, cls)
        lines = text.splitlines()
        depth = 0
        main_class_seen = False
        for idx, line in enumerate(lines):
            if not main_class_seen and re.search(r"\b(class|enum)\s+" + re.escape(cls) + r"\b", line):
                main_class_seen = True
            match = None
            if main_class_seen and depth == 1:
                match = re.match(r"\s*private\s+(?!static)([\w<>?,.]+)\s+(\w+)\s*(?:=\s*[^;]+)?;", line)
            if not match:
                depth += line.count("{") - line.count("}")
                continue
            typ, field = match.groups()
            annotations = []
            cursor = idx - 1
            while cursor >= 0:
                candidate = lines[cursor].strip()
                if candidate.startswith("@"):
                    annotations.append(candidate)
                    cursor -= 1
                    continue
                if not candidate or candidate.startswith("//") or candidate.startswith("*") or candidate.startswith("/**") or candidate.startswith("*/"):
                    cursor -= 1
                    continue
                break
            context = " ".join(reversed(annotations))
            required = "是" if "nullable = false" in context or typ in {"int", "long", "double", "boolean"} else "否"
            editable = "否" if field in {"id", "tenantId", "createdAt", "updatedAt", "version", "traceId"} else "是（受流程约束）"
            source = "系统生成" if field in {"id", "tenantId", "createdAt", "updatedAt", "version", "traceId"} else "用户/API/业务计算"
            sync = "不外发" if cls in {"ConfigEntity", "SysUserRole"} or field in {"passwordHash", "configValue", "rawText", "filePath"} else "按对象映射配置"
            issue = "现有系统字段；通过元数据扩展" if editable.startswith("是") else "系统字段，不允许删除"
            if field in {"department", "positionName", "interviewerName", "candidateName"}:
                issue = "文本快照/重复语义；新增正式外键，保留历史快照"
            if field in {"phone", "email", "salaryOffer", "configValue"}:
                issue = "敏感字段；加密、脱敏并审计访问"
            if field in {"status", "offerStatus", "dedupStatus", "lifecycleStatus"}:
                issue = "枚举需集中定义并纳入状态机/版本管理"
            output.append([
                f"{module}\n{table}", f"{FIELD_LABELS.get(field, field)}\n{field}", typ,
                f"{required}/{editable}", f"{source}\n{cls}业务", sync,
                "是/系统字段", issue,
            ])
            depth += line.count("{") - line.count("}")
    sql_extra = {
        "hr_recruitment_channel": ["id", "tenant_id", "channel_name", "channel_type", "contact_info", "cost_per_year", "status", "created_at"],
        "hr_recruitment_stats": ["id", "tenant_id", "stat_date", "channel_id", "resume_count", "invite_count", "interview_count", "pass_count", "offer_count", "entry_count", "created_at"],
        "integration_webhook_inbox": ["id", "tenant_id", "connector_type", "external_event_id", "payload_hash", "payload_text", "status", "error_message", "received_at", "processed_at", "created_at", "updated_at"],
        "integration_outbox": ["id", "tenant_id", "connector_type", "event_type", "aggregate_type", "aggregate_id", "business_version", "payload_json", "status", "attempts", "next_retry_at", "last_error", "delivered_at", "created_at", "updated_at"],
        "integration_field_mapping": ["id", "tenant_id", "connector_type", "object_type", "external_object_id", "direction", "mapping_json", "mapping_version", "active", "created_at", "updated_at"],
    }
    for table, fields in sql_extra.items():
        for field in fields:
            sensitive = field in {"payload_text", "payload_json", "mapping_json"}
            output.append([
                f"SQL迁移\n{table}", f"{field}\n{field}", "SQL定义", "按SQL/系统",
                "V2/V8迁移脚本", "集成字段按连接器配置", "是/系统字段",
                "载荷需加密/脱敏并设置保留期" if sensitive else "缺少JPA实体或管理界面，需补齐",
            ])
    return output


def add_inventory(doc: Document) -> None:
    rows = java_inventory()
    header = rows[0]
    groups: dict[str, list[list[str]]] = {}
    for row in rows[1:]:
        groups.setdefault(row[0], []).append(row)
    for group, group_rows in groups.items():
        p = doc.add_paragraph()
        p.paragraph_format.space_before = Pt(8)
        p.paragraph_format.space_after = Pt(4)
        p.paragraph_format.keep_with_next = True
        font_run(p.add_run(group.replace("\n", " / ")), size=10, bold=True, color=BLUE)
        add_table(doc, [header, *group_rows], total=12960, font_size=6.5)


def collect_headings(lines: list[str]) -> list[str]:
    return [line[3:].strip() for line in lines if line.startswith("## ") and not line.startswith("### ")]


def build() -> None:
    lines = SOURCE.read_text(encoding="utf-8").splitlines()
    doc = Document()
    configure_styles(doc)
    add_cover(doc)
    headings = [h for h in collect_headings(lines) if not h.startswith("附录")]
    add_static_toc(doc, headings)
    start = next(i for i, line in enumerate(lines) if line.startswith("## 文档控制"))
    i = start
    in_code = False
    code_lines: list[str] = []
    while i < len(lines):
        line = lines[i]
        if line.startswith("```"):
            if in_code:
                p = doc.add_paragraph()
                p.paragraph_format.left_indent = Inches(0.18)
                p.paragraph_format.space_before = Pt(4)
                p.paragraph_format.space_after = Pt(8)
                set_cell_text = "\n".join(code_lines)
                run = p.add_run(set_cell_text)
                font_run(run, size=8.5, color=DARK_BLUE, latin="Consolas", east="Microsoft YaHei")
                in_code = False
                code_lines = []
            else:
                in_code = True
            i += 1
            continue
        if in_code:
            code_lines.append(line)
            i += 1
            continue
        if line.startswith("|"):
            table_lines = []
            while i < len(lines) and lines[i].startswith("|"):
                table_lines.append(lines[i])
                i += 1
            rows = [[cell.strip() for cell in row.strip().strip("|").split("|")] for row in table_lines]
            if len(rows) >= 2 and all(re.fullmatch(r"[:\- ]+", c) for c in rows[1]):
                rows.pop(1)
            wide = len(rows[0]) >= 8
            if wide:
                section = doc.add_section(WD_SECTION.NEW_PAGE)
                apply_section(section, landscape=True)
                add_table(doc, rows, total=12960)
                section = doc.add_section(WD_SECTION.NEW_PAGE)
                apply_section(section, landscape=False)
            else:
                add_table(doc, rows)
            continue
        if line.startswith("## 附录 A"):
            section = doc.add_section(WD_SECTION.NEW_PAGE)
            apply_section(section, landscape=True)
            doc.add_heading(line[3:].strip(), level=1)
            i += 1
            while i < len(lines) and not lines[i].startswith("## 附录 B"):
                if lines[i].strip():
                    p = doc.add_paragraph()
                    parse_inline(p, lines[i].strip())
                i += 1
            add_inventory(doc)
            section = doc.add_section(WD_SECTION.NEW_PAGE)
            apply_section(section, landscape=False)
            continue
        if line.startswith("### "):
            doc.add_heading(line[4:].strip(), level=2)
        elif line.startswith("## "):
            doc.add_heading(line[3:].strip(), level=1)
        elif line.startswith("# "):
            pass
        elif re.match(r"^\d+\. ", line):
            p = doc.add_paragraph(style="List Number")
            parse_inline(p, re.sub(r"^\d+\. ", "", line))
        elif line.startswith("- "):
            p = doc.add_paragraph(style="List Bullet")
            parse_inline(p, line[2:])
        elif line.startswith("> "):
            p = doc.add_paragraph()
            p.paragraph_format.left_indent = Inches(0.18)
            p.paragraph_format.space_before = Pt(3)
            p.paragraph_format.space_after = Pt(5)
            parse_inline(p, line[2:], size=10.5, color=MUTED)
        elif line.strip():
            p = doc.add_paragraph()
            parse_inline(p, line.strip())
        i += 1

    core = doc.core_properties
    core.title = "智能人事系统升级改造方案"
    core.subject = "基于现有 resume-screener 的实施级升级设计"
    core.author = "智能人事系统项目组"
    core.keywords = "智能人事, 招聘, 简道云, 钉钉, 字段映射, 状态机"
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    doc.save(OUTPUT)
    print(OUTPUT)


if __name__ == "__main__":
    build()
