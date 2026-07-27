package com.hr.screener.integration.connector.dingtalk;

import com.hr.screener.entity.Department;
import com.hr.screener.integration.model.IntegrationSyncTask;
import com.hr.screener.integration.service.ExternalRecordMappingService;
import com.hr.screener.integration.service.IntegrationCursorService;
import com.hr.screener.integration.service.IntegrationTaskService;
import com.hr.screener.organization.*;
import com.hr.screener.repository.DepartmentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * 钉钉组织/员工同步服务。
 *
 * <p>设计要点：
 * <ul>
 *   <li>幂等：通过 ExternalRecordMappingService 比较版本/内容哈希，无变化跳过写入</li>
 *   <li>事务：每个任务一个事务，失败回滚但不影响其他任务</li>
 *   <li>游标：增量同步基于 IntegrationCursor 推进水位时间</li>
 *   <li>对账：本地映射数 vs 远程数，差异输出但不自动删除（人工确认）</li>
 *   <li>错误：DingTalkApiException 区分可重试与死信</li>
 * </ul>
 */
@Service
public class DingTalkOrgSyncService {

    private static final Logger log = LoggerFactory.getLogger(DingTalkOrgSyncService.class);
    public static final String CONNECTOR = "DINGTALK";
    public static final String OBJECT_DEPARTMENT = "DEPARTMENT";
    public static final String OBJECT_EMPLOYEE = "EMPLOYEE";
    public static final String OBJECT_RESIGNATION = "RESIGNATION";

    /** 钉钉同步默认批大小 */
    private static final int PAGE_SIZE = 100;

    private final DepartmentRepository departments;
    private final EmployeeRepository employees;
    private final EmploymentRepository employments;
    private final EmployeeDepartmentRepository employeeDepartments;
    private final ExternalRecordMappingService mappings;
    private final IntegrationCursorService cursors;
    private final IntegrationTaskService tasks;
    private final DingTalkOrgClient orgClient;
    private final DingTalkConfig config;
    private final DingTalkResignationHandler resignationHandler;

    public DingTalkOrgSyncService(DepartmentRepository departments,
                                  EmployeeRepository employees,
                                  EmploymentRepository employments,
                                  EmployeeDepartmentRepository employeeDepartments,
                                  ExternalRecordMappingService mappings,
                                  IntegrationCursorService cursors,
                                  IntegrationTaskService tasks,
                                  DingTalkOrgClient orgClient,
                                  DingTalkConfig config,
                                  DingTalkResignationHandler resignationHandler) {
        this.departments = departments;
        this.employees = employees;
        this.employments = employments;
        this.employeeDepartments = employeeDepartments;
        this.mappings = mappings;
        this.cursors = cursors;
        this.tasks = tasks;
        this.orgClient = orgClient;
        this.config = config;
        this.resignationHandler = resignationHandler;
    }

    // ==================== 部门全量同步 ====================

    @Transactional
    public SyncResult syncDepartments(Long taskId) {
        IntegrationSyncTask task = tasks.getTenantTask(taskId);
        try {
            List<DingTalkOrgDto.Department> remote = orgClient.listAllDepartments();
            int created = 0;
            int updated = 0;
            int unchanged = 0;
            for (DingTalkOrgDto.Department dto : remote) {
                String externalId = String.valueOf(dto.deptId());
                String contentHash = hashDepartment(dto);
                Optional<ExternalRecordMappingService.Lookup> existing = mappings
                        .find(CONNECTOR, OBJECT_DEPARTMENT, externalId)
                        .map(m -> new ExternalRecordMappingService.Lookup(
                                m.getLocalId(), m.getContentHash(), m.isTombstone()));
                if (existing.isEmpty() || existing.get().localId() == null) {
                    Department d = new Department();
                    d.setDeptCode(externalId);
                    d.setDeptName(dto.name());
                    d.setExternalParentId(dto.parentId() > 0 ? String.valueOf(dto.parentId()) : null);
                    d.setExternalFullPath(dto.fullPath());
                    d.setExternalStatus("ACTIVE");
                    d.setSyncedAt(LocalDateTime.now());
                    d.setSyncSource("DINGTALK");
                    d.setLifecycleStatus("ACTIVE");
                    d.setStatus("ACTIVE");
                    // parentId 在所有部门 upsert 完成后回填
                    d = departments.save(d);
                    mappings.upsert(CONNECTOR, OBJECT_DEPARTMENT, externalId,
                            OBJECT_DEPARTMENT, d.getId(), String.valueOf(dto.deptId()), contentHash);
                    created++;
                } else {
                    Department d = departments.findByIdAndTenantId(existing.get().localId(),
                            task.getTenantId()).orElse(null);
                    if (d == null) {
                        log.warn("部门映射存在但本地记录缺失：externalId={}, localId={}",
                                externalId, existing.get().localId());
                        continue;
                    }
                    if (contentHash.equals(existing.get().contentHash()) && !existing.get().tombstone()) {
                        unchanged++;
                        continue;
                    }
                    d.setDeptName(dto.name());
                    d.setExternalParentId(dto.parentId() > 0 ? String.valueOf(dto.parentId()) : null);
                    d.setExternalFullPath(dto.fullPath());
                    d.setExternalStatus("ACTIVE");
                    d.setSyncedAt(LocalDateTime.now());
                    d.setSyncSource("DINGTALK");
                    d.setLifecycleStatus("ACTIVE");
                    departments.save(d);
                    mappings.upsert(CONNECTOR, OBJECT_DEPARTMENT, externalId,
                            OBJECT_DEPARTMENT, d.getId(), String.valueOf(dto.deptId()), contentHash);
                    updated++;
                }
            }
            // 回填 parentId（本地 hr_department.parent_id）—— 基于已建立的 mapping
            backfillDepartmentParentIds(task.getTenantId());

            tasks.markSucceeded(taskId);
            return new SyncResult(true, created, updated, unchanged, remote.size(),
                    "部门同步完成", null);
        } catch (DingTalkApiException e) {
            handleFailure(taskId, e);
            return new SyncResult(false, 0, 0, 0, 0, e.getMessage(), e.getErrorCode());
        } catch (Exception e) {
            handleFailure(taskId, new DingTalkApiException("UNKNOWN", e.getMessage(), e));
            return new SyncResult(false, 0, 0, 0, 0, e.getMessage(), "UNKNOWN");
        }
    }

    private void backfillDepartmentParentIds(Long tenantId) {
        List<Department> all = departments.findByTenantIdAndLifecycleStatus(tenantId, "ACTIVE");
        Map<String, Long> externalToLocal = new HashMap<>();
        for (Department d : all) {
            // 通过 mapping 找到 externalId；为简化，遍历 mapping
            mappings.findByLocal(CONNECTOR, OBJECT_DEPARTMENT, d.getId())
                    .ifPresent(m -> externalToLocal.put(m.getExternalId(), d.getId()));
        }
        for (Department d : all) {
            if (d.getExternalParentId() == null) continue;
            Long localParentId = externalToLocal.get(d.getExternalParentId());
            if (localParentId != null && !localParentId.equals(d.getParentId())) {
                d.setParentId(localParentId);
                departments.save(d);
            }
        }
    }

    // ==================== 员工全量同步 ====================

    @Transactional
    public SyncResult syncEmployees(Long taskId) {
        IntegrationSyncTask task = tasks.getTenantTask(taskId);
        try {
            // 1. 拉取所有部门
            List<DingTalkOrgDto.Department> remoteDepts = orgClient.listAllDepartments();
            // 加上根部门 1（钉钉根部门不出现在 listsub 结果）
            Set<Long> allDeptIds = new LinkedHashSet<>();
            allDeptIds.add(1L);
            for (DingTalkOrgDto.Department d : remoteDepts) {
                allDeptIds.add(d.deptId());
            }

            int created = 0, updated = 0, unchanged = 0;
            Set<String> seenUserids = new HashSet<>();
            Map<String, Long> useridToLocal = new HashMap<>();

            for (Long deptId : allDeptIds) {
                long cursor = 0;
                boolean hasMore = true;
                while (hasMore) {
                    DingTalkOrgDto.PageResult<String> page =
                            orgClient.listUserIdsOfDepartment(deptId, cursor, PAGE_SIZE);
                    for (String userid : page.list()) {
                        if (seenUserids.contains(userid)) continue;
                        seenUserids.add(userid);
                        DingTalkOrgDto.Employee detail = orgClient.getUserDetail(userid);
                        int delta = upsertEmployee(task.getTenantId(), detail, useridToLocal);
                        if (delta == 1) created++;
                        else if (delta == 2) updated++;
                        else unchanged++;
                    }
                    hasMore = page.hasMore();
                    cursor = page.nextCursor();
                }
            }

            // 2. 重建员工多部门关系快照：每个员工重新拉 detail 的 dept_id_list
            //    （上面循环里已经存了 useridToLocal，可直接复用 detail.deptIdList()）
            // 为了简化、避免重复调用 detail，将 dept_id_list 在 upsert 时同时写入 employee_department。
            // 已在 upsertEmployee 内完成。

            // 3. 推进游标（全量同步完成后，水位=now）
            cursors.saveCursor(CONNECTOR, OBJECT_EMPLOYEE,
                    String.valueOf(System.currentTimeMillis()), LocalDateTime.now());

            tasks.markSucceeded(taskId);
            return new SyncResult(true, created, updated, unchanged, seenUserids.size(),
                    "员工同步完成", null);
        } catch (DingTalkApiException e) {
            handleFailure(taskId, e);
            return new SyncResult(false, 0, 0, 0, 0, e.getMessage(), e.getErrorCode());
        } catch (Exception e) {
            handleFailure(taskId, new DingTalkApiException("UNKNOWN", e.getMessage(), e));
            return new SyncResult(false, 0, 0, 0, 0, e.getMessage(), "UNKNOWN");
        }
    }

    /**
     * @return 1=新建, 2=更新, 0=无变化
     */
    private int upsertEmployee(Long tenantId, DingTalkOrgDto.Employee dto,
                               Map<String, Long> useridToLocal) {
        String externalId = dto.userid();
        String contentHash = hashEmployee(dto);
        Optional<ExternalRecordMappingService.Lookup> existing = mappings
                .find(CONNECTOR, OBJECT_EMPLOYEE, externalId)
                .map(m -> new ExternalRecordMappingService.Lookup(
                        m.getLocalId(), m.getContentHash(), m.isTombstone()));

        Employee emp;
        int delta;
        if (existing.isEmpty() || existing.get().localId() == null) {
            emp = new Employee();
            applyEmployeeFields(emp, dto);
            emp = employees.save(emp);
            mappings.upsert(CONNECTOR, OBJECT_EMPLOYEE, externalId,
                    OBJECT_EMPLOYEE, emp.getId(), externalId, contentHash);
            delta = 1;
        } else {
            emp = employees.findByIdAndTenantId(existing.get().localId(), tenantId).orElse(null);
            if (emp == null) {
                emp = new Employee();
                applyEmployeeFields(emp, dto);
                emp = employees.save(emp);
                mappings.upsert(CONNECTOR, OBJECT_EMPLOYEE, externalId,
                        OBJECT_EMPLOYEE, emp.getId(), externalId, contentHash);
                delta = 1;
            } else if (contentHash.equals(existing.get().contentHash()) && !existing.get().tombstone()) {
                delta = 0;
            } else {
                applyEmployeeFields(emp, dto);
                employees.save(emp);
                mappings.upsert(CONNECTOR, OBJECT_EMPLOYEE, externalId,
                        OBJECT_EMPLOYEE, emp.getId(), externalId, contentHash);
                delta = 2;
            }
        }
        useridToLocal.put(externalId, emp.getId());

        // 重建员工多部门关系快照（全量替换）
        rebuildEmployeeDepartments(tenantId, emp.getId(), dto.deptIdList());

        // 维护任职档案：当前 active 不存在则插入
        if (dto.deptIdList() != null && dto.deptIdList().length > 0) {
            Long primaryDept = resolveLocalDepartmentId(tenantId, dto.deptIdList()[0]);
            long activeCount = employments.countByTenantIdAndEmployeeIdAndEndDateIsNull(tenantId, emp.getId());
            if (activeCount == 0) {
                Employment e = new Employment();
                e.setEmployeeId(emp.getId());
                e.setDepartmentId(primaryDept);
                e.setPositionName(dto.title());
                e.setPrimary(true);
                e.setStartDate(dto.hireDate() != null ? dto.hireDate() : LocalDate.now());
                e.setLifecycleStatus("ACTIVE");
                employments.save(e);
            }
        }
        return delta;
    }

    private void applyEmployeeFields(Employee emp, DingTalkOrgDto.Employee dto) {
        emp.setName(dto.name());
        emp.setGender(dto.gender());
        // phone/email 暂存明文，待信封加密层在 E09 实现后替换
        emp.setPhone(dto.mobile());
        emp.setPhoneHash(hashNormalize(dto.mobile()));
        emp.setEmail(dto.email());
        emp.setEmailHash(hashNormalize(dto.email()));
        emp.setAvatar(dto.avatar());
        emp.setJobNumber(dto.jobNumber());
        emp.setTitle(dto.title());
        emp.setDingtalkUserId(dto.userid());
        emp.setUnionId(dto.unionid());
        emp.setOpenId(dto.openId());
        emp.setHiredAt(dto.hireDate());
        emp.setWorkLocation(dto.workPlace());
        emp.setEmploymentStatus("ON_JOB");
        emp.setLifecycleStatus("ACTIVE");
    }

    private void rebuildEmployeeDepartments(Long tenantId, Long employeeId, Long[] externalDeptIds) {
        // 全量替换：先删后建
        employeeDepartments.deleteByTenantIdAndEmployeeId(tenantId, employeeId);
        if (externalDeptIds == null) return;
        LocalDateTime now = LocalDateTime.now();
        boolean first = true;
        for (Long extId : externalDeptIds) {
            Long localDeptId = resolveLocalDepartmentId(tenantId, extId);
            if (localDeptId == null) continue;
            EmployeeDepartment ed = new EmployeeDepartment();
            ed.setEmployeeId(employeeId);
            ed.setDepartmentId(localDeptId);
            ed.setPrimary(first);
            ed.setSyncedAt(now);
            employeeDepartments.save(ed);
            first = false;
        }
    }

    private Long resolveLocalDepartmentId(Long tenantId, Long externalDeptId) {
        if (externalDeptId == null) return null;
        return mappings.find(CONNECTOR, OBJECT_DEPARTMENT, String.valueOf(externalDeptId))
                .map(m -> m.getLocalId())
                .orElse(null);
    }

    // ==================== 离职增量同步 ====================

    @Transactional
    public SyncResult syncResignations(Long taskId) {
        IntegrationSyncTask task = tasks.getTenantTask(taskId);
        try {
            String cursorValue = cursors.getCursor(CONNECTOR, OBJECT_RESIGNATION);
            long nowMs = System.currentTimeMillis();
            long startMs;
            LocalDateTime watermark;
            if (cursorValue == null || cursorValue.isBlank()) {
                // 首次：拉最近 30 天
                startMs = nowMs - 30L * 24 * 3600 * 1000;
                watermark = LocalDateTime.now().minusDays(30);
            } else {
                startMs = Long.parseLong(cursorValue);
                watermark = LocalDateTime.ofInstant(
                        new java.util.Date(startMs).toInstant(), ZoneId.systemDefault());
            }

            int processed = 0;
            int offset = 0;
            boolean hasMore = true;
            while (hasMore) {
                DingTalkOrgDto.PageResult<DingTalkOrgDto.ResignedUserid> page =
                        orgClient.listResignedUserids(startMs, nowMs, offset, 50);
                for (DingTalkOrgDto.ResignedUserid r : page.list()) {
                    resignationHandler.handle(r.userid(), r.resignDate());
                    processed++;
                }
                hasMore = page.hasMore();
                offset = (int) page.nextCursor();
            }

            cursors.saveCursor(CONNECTOR, OBJECT_RESIGNATION,
                    String.valueOf(nowMs), LocalDateTime.now());
            tasks.markSucceeded(taskId);
            return new SyncResult(true, processed, 0, 0, processed,
                    "离职同步完成，窗口=" + watermark + " ~ now", null);
        } catch (DingTalkApiException e) {
            handleFailure(taskId, e);
            return new SyncResult(false, 0, 0, 0, 0, e.getMessage(), e.getErrorCode());
        } catch (Exception e) {
            handleFailure(taskId, new DingTalkApiException("UNKNOWN", e.getMessage(), e));
            return new SyncResult(false, 0, 0, 0, 0, e.getMessage(), "UNKNOWN");
        }
    }

    // ==================== 对账 ====================

    @Transactional(readOnly = true)
    public ReconcileResult reconcile(Long taskId) {
        IntegrationSyncTask task = tasks.getTenantTask(taskId);
        try {
            List<DingTalkOrgDto.Department> remoteDepts = orgClient.listAllDepartments();
            Set<String> remoteDeptIds = new HashSet<>();
            for (DingTalkOrgDto.Department d : remoteDepts) {
                remoteDeptIds.add(String.valueOf(d.deptId()));
            }
            long localDeptCount = mappings.countAlive(CONNECTOR, OBJECT_DEPARTMENT);

            // 员工对账：遍历所有部门拉取 userid
            Set<String> remoteUserids = new HashSet<>();
            Set<Long> allDeptIds = new LinkedHashSet<>();
            allDeptIds.add(1L);
            for (DingTalkOrgDto.Department d : remoteDepts) allDeptIds.add(d.deptId());
            for (Long deptId : allDeptIds) {
                long cursor = 0;
                boolean hasMore = true;
                while (hasMore) {
                    DingTalkOrgDto.PageResult<String> page =
                            orgClient.listUserIdsOfDepartment(deptId, cursor, PAGE_SIZE);
                    remoteUserids.addAll(page.list());
                    hasMore = page.hasMore();
                    cursor = page.nextCursor();
                }
            }
            long localEmployeeCount = mappings.countAlive(CONNECTOR, OBJECT_EMPLOYEE);

            tasks.markSucceeded(taskId);
            return new ReconcileResult(
                    remoteDeptIds.size(), localDeptCount,
                    remoteUserids.size(), localEmployeeCount,
                    Math.toIntExact(remoteDeptIds.size() - localDeptCount),
                    Math.toIntExact(remoteUserids.size() - localEmployeeCount));
        } catch (DingTalkApiException e) {
            handleFailure(taskId, e);
            throw e;
        } catch (Exception e) {
            handleFailure(taskId, new DingTalkApiException("UNKNOWN", e.getMessage(), e));
            throw new RuntimeException(e);
        }
    }

    // ==================== 失败处理 ====================

    private void handleFailure(Long taskId, DingTalkApiException e) {
        String code = e.getErrorCode();
        boolean retryable = "NETWORK".equals(code) || code == null || code.startsWith("HTTP_5")
                || "ERR_-1".equals(code);
        int attempts = tasks.getTenantTask(taskId).getAttemptCount();
        int maxAttempts = tasks.getTenantTask(taskId).getMaxAttempts();
        LocalDateTime next = LocalDateTime.now().plusMinutes(retryable ? 5 : 30);
        if (attempts >= maxAttempts) {
            tasks.markDeadLetter(taskId, code, e.getMessage());
            log.error("钉钉同步任务进入死信：taskId={}, code={}, msg={}", taskId, code, e.getMessage());
        } else {
            tasks.markExecutionFailed(taskId, code, e.getMessage(), next);
            log.warn("钉钉同步任务标记重试：taskId={}, code={}, attempts={}/{}, next={}",
                    taskId, code, attempts, maxAttempts, next);
        }
    }

    // ==================== 哈希工具 ====================

    private static String hashDepartment(DingTalkOrgDto.Department d) {
        return sha256("dept=" + d.deptId() + "|name=" + d.name()
                + "|parent=" + d.parentId() + "|path=" + d.fullPath());
    }

    private static String hashEmployee(DingTalkOrgDto.Employee e) {
        return sha256("userid=" + e.userid()
                + "|name=" + e.name()
                + "|title=" + e.title()
                + "|jobNumber=" + e.jobNumber()
                + "|mobile=" + (e.mobile() == null ? "" : e.mobile())
                + "|email=" + (e.email() == null ? "" : e.email())
                + "|hireDate=" + e.hireDate()
                + "|depts=" + (e.deptIdList() == null ? "" : Arrays.toString(e.deptIdList())));
    }

    /** 标准化哈希：手机/邮箱搜索哈希（小写、去空格、去前后+86） */
    private static String hashNormalize(String value) {
        if (value == null || value.isBlank()) return null;
        String normalized = value.trim().toLowerCase();
        if (normalized.startsWith("+86")) normalized = normalized.substring(3);
        if (normalized.startsWith("86")) normalized = normalized.substring(2);
        return sha256("v1:" + normalized);
    }

    private static String sha256(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    // ==================== 结果对象 ====================

    public record SyncResult(boolean success, int created, int updated, int unchanged,
                             int totalRemote, String message, String errorCode) { }

    public record ReconcileResult(int remoteDeptCount, long localDeptCount,
                                  int remoteEmployeeCount, long localEmployeeCount,
                                  int deptDiff, int employeeDiff) {
        public boolean aligned() {
            return deptDiff == 0 && employeeDiff == 0;
        }
    }
}
