package com.hr.screener.entity;

import jakarta.persistence.*;

/**
 * 用户-角色关联表
 */
@Entity
@Table(name = "sys_user_role")
@IdClass(SysUserRole.SysUserRoleId.class)
public class SysUserRole {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Id
    @Column(name = "role_id")
    private Long roleId;

    // Getters and Setters
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getRoleId() { return roleId; }
    public void setRoleId(Long roleId) { this.roleId = roleId; }

    // 复合主键类
    public static class SysUserRoleId implements java.io.Serializable {
        private Long userId;
        private Long roleId;

        public SysUserRoleId() {}

        public SysUserRoleId(Long userId, Long roleId) {
            this.userId = userId;
            this.roleId = roleId;
        }

        // Getters and Setters
        public Long getUserId() { return userId; }
        public void setUserId(Long userId) { this.userId = userId; }
        public Long getRoleId() { return roleId; }
        public void setRoleId(Long roleId) { this.roleId = roleId; }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            SysUserRoleId that = (SysUserRoleId) o;
            return java.util.Objects.equals(userId, that.userId) &&
                   java.util.Objects.equals(roleId, that.roleId);
        }

        @Override
        public int hashCode() {
            return java.util.Objects.hash(userId, roleId);
        }
    }
}