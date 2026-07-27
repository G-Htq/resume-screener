package com.hr.screener.integration.connector.dingtalk;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.util.List;

/**
 * 钉钉组织/员工 API 返回的 DTO（与本地实体解耦，便于 SyncService 消费）。
 */
public final class DingTalkOrgDto {

    private DingTalkOrgDto() { }

    public record Department(
            long deptId,
            String name,
            long parentId,
            String deptGroupKey,
            Integer createDeptGroup,
            Integer autoAddUser,
            Integer autoApproveApply,
            String fullPath) { }

    public record Employee(
            String userid,
            String name,
            String mobile,
            String email,
            String title,
            String avatar,
            String jobNumber,
            Long[] deptIdList,
            Long deptOrder,
            String unionid,
            String openId,
            String gender,
            LocalDate hireDate,
            String workPlace) { }

    public record ResignedUserid(String userid, LocalDate resignDate) { }

    public record PageResult<T>(List<T> list, boolean hasMore, long nextCursor) { }
}
