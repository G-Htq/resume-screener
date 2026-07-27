package com.hr.screener.auth;

import cn.dev33.satoken.stp.StpUtil;
import com.hr.screener.entity.SysUser;
import com.hr.screener.entity.SysRole;
import com.hr.screener.repository.SysUserRepository;
import com.hr.screener.repository.SysRoleRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import jakarta.persistence.*;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final SysUserRepository userRepository;
    private final SysRoleRepository roleRepository;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @PersistenceContext
    private EntityManager entityManager;

    public AuthController(SysUserRepository userRepository, SysRoleRepository roleRepository) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> body) {
        String username = body.get("username");
        String password = body.get("password");

        SysUser user = userRepository.findByUsername(username)
                .orElse(null);
        if (user == null || !passwordEncoder.matches(password, user.getPasswordHash())) {
            return ResponseEntity.status(401).body(Map.of("error", "用户名或密码错误"));
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            return ResponseEntity.status(403).body(Map.of("error", "账号已被禁用"));
        }

        StpUtil.login(user.getId());
        StpUtil.getSession().set("tenantId", user.getTenantId());
        StpUtil.getSession().set("userId", user.getId());
        StpUtil.getSession().set("username", user.getUsername());

        // Get user roles
        @SuppressWarnings("unchecked")
        List<SysRole> roles = entityManager.createNativeQuery(
                "SELECT r.* FROM sys_role r INNER JOIN sys_user_role ur ON r.id = ur.role_id WHERE ur.user_id = :userId", SysRole.class)
                .setParameter("userId", user.getId())
                .getResultList();

        List<String> roleCodes = roles.stream().map(SysRole::getRoleCode).collect(Collectors.toList());
        StpUtil.getSession().set("roles", String.join(",", roleCodes));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", StpUtil.getTokenValue());
        result.put("userId", user.getId());
        result.put("username", user.getUsername());
        result.put("realName", user.getRealName());
        result.put("tenantId", user.getTenantId());
        result.put("roles", roleCodes);

        return ResponseEntity.ok(result);
    }

    /**
     * 创建用户（管理员邀请制，M3 修复）
     *
     * 不再公开：仅登录的管理员可调用，新用户绑定到管理员所在租户（不接受客户端自填 tenantId），
     * 默认授予只读 HR_VIEWER 角色，roleCode 仅允许 HR_MANAGER/HR_VIEWER（防止自授 SUPER_ADMIN/TENANT_ADMIN）。
     */
    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> body) {
        // 必须已登录（SaTokenConfig 已对 /api/auth/** 放行，这里显式校验）
        if (!StpUtil.isLogin()) {
            return ResponseEntity.status(401).body(Map.of("error", "请联系管理员开通账号"));
        }
        Long adminTenantId = (Long) StpUtil.getSession().get("tenantId");
        String adminRoles = (String) StpUtil.getSession().get("roles");
        boolean isAdmin = adminRoles != null
                && (adminRoles.contains("SUPER_ADMIN") || adminRoles.contains("TENANT_ADMIN"));
        if (!isAdmin) {
            return ResponseEntity.status(403).body(Map.of("error", "仅管理员可创建账号"));
        }

        String username = body.get("username");
        String password = body.get("password");
        String realName = body.getOrDefault("realName", "");
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "用户名和密码不能为空"));
        }

        if (userRepository.existsByUsername(username)) {
            return ResponseEntity.badRequest().body(Map.of("error", "用户名已存在"));
        }

        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRealName(realName);
        // 绑定到管理员所在租户，忽略客户端传入的 tenantId
        user.setTenantId(adminTenantId);
        user = userRepository.save(user);
        final Long savedUserId = user.getId();

        // 默认只读角色；管理员可指定 HR_MANAGER，但禁止授予超管/租户管理员
        String requestedRole = body.getOrDefault("roleCode", "HR_VIEWER");
        String grantedRole = "HR_MANAGER".equals(requestedRole) ? "HR_MANAGER" : "HR_VIEWER";
        roleRepository.findByRoleCode(grantedRole).ifPresent(role -> {
            entityManager.createNativeQuery("INSERT INTO sys_user_role (user_id, role_id) VALUES (:uid, :rid)")
                    .setParameter("uid", savedUserId)
                    .setParameter("rid", role.getId())
                    .executeUpdate();
        });

        return ResponseEntity.ok(Map.of("message", "用户创建成功", "userId", savedUserId, "role", grantedRole));
    }

    @GetMapping("/check")
    public ResponseEntity<?> check() {
        if (!StpUtil.isLogin()) {
            return ResponseEntity.status(401).body(Map.of("loggedIn", false));
        }
        var session = StpUtil.getSession();
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("loggedIn", true);
        info.put("userId", session.get("userId"));
        info.put("username", session.get("username"));
        info.put("tenantId", session.get("tenantId"));
        String roles = (String) session.get("roles");
        info.put("roles", roles != null ? Arrays.asList(roles.split(",")) : List.of());
        return ResponseEntity.ok(info);
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout() {
        StpUtil.logout();
        return ResponseEntity.ok(Map.of("message", "已退出登录"));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me() {
        Long userId = (Long) StpUtil.getSession().get("userId");
        SysUser user = userRepository.findById(userId).orElse(null);
        if (user == null) return ResponseEntity.status(404).body(Map.of("error", "用户不存在"));

        Map<String, Object> info = new LinkedHashMap<>();
        info.put("id", user.getId());
        info.put("username", user.getUsername());
        info.put("realName", user.getRealName());
        info.put("phone", user.getPhone());
        info.put("email", user.getEmail());
        info.put("tenantId", user.getTenantId());
        if (user.getTenant() != null) {
            info.put("tenantName", user.getTenant().getTenantName());
        }
        String roles = (String) StpUtil.getSession().get("roles");
        info.put("roles", roles != null ? Arrays.asList(roles.split(",")) : List.of());
        return ResponseEntity.ok(info);
    }
}
