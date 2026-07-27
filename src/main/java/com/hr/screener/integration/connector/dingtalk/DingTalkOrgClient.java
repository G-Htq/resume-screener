package com.hr.screener.integration.connector.dingtalk;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 钉钉组织/员工 API 包装。
 *
 * <p>实现策略：
 * <ul>
 *   <li>全量部门：从根部门 (dept_id=1) 调用 listsub 递归，避免 listall 的字段缺失</li>
 *   <li>员工：按部门遍历 user/list 分页拉取，去重 by userid</li>
 *   <li>离职：通过 hrm/employee/querydimission 拉取时间窗口内离职 userid</li>
 * </ul>
 */
@Component
public class DingTalkOrgClient {

    private static final Logger log = LoggerFactory.getLogger(DingTalkOrgClient.class);
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final DingTalkHttpClient http;
    private final ObjectMapper mapper;

    public DingTalkOrgClient(DingTalkHttpClient http, ObjectMapper mapper) {
        this.http = http;
        this.mapper = mapper;
    }

    /**
     * 拉取所有部门（不含根部门本身，钉钉根部门无业务意义）。
     * 从 deptId=1 开始递归 listsub。
     */
    public List<DingTalkOrgDto.Department> listAllDepartments() {
        List<DingTalkOrgDto.Department> result = new ArrayList<>();
        Map<Long, String> fullPathMap = new LinkedHashMap<>();
        recurseDepartments(1L, "ROOT", result, fullPathMap);
        return result;
    }

    private void recurseDepartments(long parentId, String parentPath,
                                    List<DingTalkOrgDto.Department> result,
                                    Map<Long, String> fullPathMap) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dept_id", parentId);
        JsonNode resp = http.topApi("/topapi/v2/department/listsub", body);
        JsonNode arr = resp.path("result");
        if (!arr.isArray()) return;
        for (JsonNode node : arr) {
            long deptId = node.path("dept_id").asLong();
            String name = node.path("name").asText("");
            long pid = node.path("parent_id").asLong(parentId);
            String fullPath = parentPath.equals("ROOT") ? name : parentPath + "/" + name;
            fullPathMap.put(deptId, fullPath);
            DingTalkOrgDto.Department dept = new DingTalkOrgDto.Department(
                    deptId, name, pid,
                    node.path("dept_group_key").asText(null),
                    node.path("create_dept_group").asInt(0),
                    node.path("auto_add_user").asInt(0),
                    node.path("auto_approve_apply").asInt(0),
                    fullPath);
            result.add(dept);
            // 钉钉对单次 listsub 限制返回直接子部门，深度优先递归
            recurseDepartments(deptId, fullPath, result, fullPathMap);
        }
    }

    /**
     * 拉取指定部门下的员工 userid 列表（不含子部门）。
     */
    public DingTalkOrgDto.PageResult<String> listUserIdsOfDepartment(long deptId, long cursor, int size) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dept_id", deptId);
        body.put("cursor", cursor);
        body.put("size", Math.min(size, 100));
        JsonNode resp = http.topApi("/topapi/v2/user/list", body);
        JsonNode result = resp.path("result");
        List<String> userids = new ArrayList<>();
        JsonNode list = result.path("list");
        if (list.isArray()) {
            for (JsonNode u : list) {
                String uid = u.path("userid").asText("");
                if (!uid.isEmpty()) userids.add(uid);
            }
        }
        boolean hasMore = result.path("has_more").asBoolean(false);
        long nextCursor = result.path("next_cursor").asLong(0);
        return new DingTalkOrgDto.PageResult<>(userids, hasMore, nextCursor);
    }

    /**
     * 获取员工详情。
     */
    public DingTalkOrgDto.Employee getUserDetail(String userid) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("userid", userid);
        JsonNode resp = http.topApi("/topapi/v2/user/get", body);
        JsonNode r = resp.path("result");
        Long[] deptIds = null;
        JsonNode deptList = r.path("dept_id_list");
        if (deptList.isArray()) {
            deptIds = new Long[deptList.size()];
            for (int i = 0; i < deptList.size(); i++) {
                deptIds[i] = deptList.get(i).asLong();
            }
        }
        LocalDate hireDate = parseDate(r.path("hire_date").asText(""));
        return new DingTalkOrgDto.Employee(
                r.path("userid").asText(""),
                r.path("name").asText(""),
                r.path("mobile").asText(null),
                r.path("email").asText(null),
                r.path("title").asText(null),
                r.path("avatar").asText(null),
                r.path("job_number").asText(null),
                deptIds,
                r.path("dept_order").asLong(0),
                r.path("unionid").asText(null),
                r.path("open_id").asText(null),
                parseGender(r.path("gender").asText("")),
                hireDate,
                r.path("work_place").asText(null));
    }

    /**
     * 查询时间窗口内的离职员工 userid 列表。
     *
     * @param startMs 包含，毫秒时间戳
     * @param endMs   包含，毫秒时间戳
     */
    public DingTalkOrgDto.PageResult<DingTalkOrgDto.ResignedUserid> listResignedUserids(
            long startMs, long endMs, int offset, int size) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("offset", offset);
        body.put("size", Math.min(size, 50));
        body.put("start_time", startMs);
        body.put("end_time", endMs);
        JsonNode resp = http.topApi("/topapi/smartwork/hrm/employee/querydimission", body);
        JsonNode result = resp.path("result");
        List<DingTalkOrgDto.ResignedUserid> userids = new ArrayList<>();
        JsonNode list = result.path("data_list");
        if (list.isArray()) {
            for (JsonNode u : list) {
                String uid = u.path("userid").asText("");
                if (uid.isEmpty()) continue;
                LocalDate resignDate = parseDate(u.path("last_working_day").asText(""));
                userids.add(new DingTalkOrgDto.ResignedUserid(uid, resignDate));
            }
        }
        boolean hasMore = result.path("has_more").asBoolean(false);
        long nextOffset = result.path("next_offset").asLong(0);
        return new DingTalkOrgDto.PageResult<>(userids, hasMore, nextOffset);
    }

    /**
     * 扫码登录回调 code 换 userid（用于 SSO，user/getuserinfo 接口）。
     */
    public String getUseridByCode(String code) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        JsonNode resp = http.topApi("/topapi/v2/user/getuserinfo", body);
        return resp.path("result").path("userid").asText("");
    }

    private static LocalDate parseDate(String text) {
        if (text == null || text.isBlank()) return null;
        try {
            return LocalDate.parse(text, DATE_FMT);
        } catch (Exception e) {
            return null;
        }
    }

    private static String parseGender(String code) {
        if (code == null) return null;
        return switch (code) {
            case "0" -> "M";
            case "1" -> "F";
            default -> null;
        };
    }
}
