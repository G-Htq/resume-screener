package com.hr.screener.controller;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.hr.screener.entity.SysTenant;
import com.hr.screener.entity.SysUser;
import com.hr.screener.entity.SysRole;
import com.hr.screener.repository.SysTenantRepository;
import com.hr.screener.repository.SysUserRepository;
import com.hr.screener.repository.SysRoleRepository;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.*;

@RestController
@RequestMapping("/api/tenants")
public class TenantController {

    private final SysTenantRepository tenantRepo;
    private final SysUserRepository userRepo;
    private final SysRoleRepository roleRepo;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @PersistenceContext
    private EntityManager em;

    public TenantController(SysTenantRepository t, SysUserRepository u, SysRoleRepository r) {
        this.tenantRepo = t; this.userRepo = u; this.roleRepo = r;
    }

    @GetMapping
    @SaCheckRole(value = {"SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public List<SysTenant> listAll() { return tenantRepo.findAll(); }

    @GetMapping("/{id}")
    @SaCheckRole(value = {"SUPER_ADMIN", "TENANT_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<SysTenant> getById(@PathVariable Long id) {
        return tenantRepo.findById(id).map(ResponseEntity::ok).orElse(ResponseEntity.notFound().build());
    }

    @PostMapping
    @SaCheckRole(value = {"SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<?> create(@RequestBody SysTenant tenant) {
        tenant.setId(null);
        tenant = tenantRepo.save(tenant);

        // Auto-create default roles for this tenant
        for (String[] r : new String[][]{
                {"TENANT_ADMIN", "部门管理员"}, {"HR_MANAGER", "HR经理"}, {"HR_VIEWER", "HR查看者"}}) {
            SysRole role = new SysRole();
            role.setTenantId(tenant.getId());
            role.setRoleCode(r[0]);
            role.setRoleName(r[1]);
            roleRepo.save(role);
        }

        return ResponseEntity.ok(tenant);
    }

    @PutMapping("/{id}")
    @SaCheckRole(value = {"SUPER_ADMIN", "TENANT_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<SysTenant> update(@PathVariable Long id, @RequestBody SysTenant updated) {
        return tenantRepo.findById(id).map(existing -> {
            existing.setTenantName(updated.getTenantName());
            existing.setTenantCode(updated.getTenantCode());
            existing.setParentId(updated.getParentId());
            existing.setContactPerson(updated.getContactPerson());
            existing.setContactEmail(updated.getContactEmail());
            existing.setContactPhone(updated.getContactPhone());
            existing.setStatus(updated.getStatus());
            return ResponseEntity.ok(tenantRepo.save(existing));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    @SaCheckRole(value = {"SUPER_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        if (id == 1L) return ResponseEntity.status(403).build(); // Can't delete default
        if (tenantRepo.existsById(id)) {
            tenantRepo.deleteById(id);
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.notFound().build();
    }

    // Get users for a tenant
    @GetMapping("/{id}/users")
    @SaCheckRole(value = {"SUPER_ADMIN", "TENANT_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public List<SysUser> getUsers(@PathVariable Long id) {
        return userRepo.findByTenantId(id);
    }

    // Create user for a tenant
    @PostMapping("/{id}/users")
    @SaCheckRole(value = {"SUPER_ADMIN", "TENANT_ADMIN"}, mode = cn.dev33.satoken.annotation.SaMode.OR)
    public ResponseEntity<?> createUser(@PathVariable Long id, @RequestBody Map<String, String> body) {
        if (!tenantRepo.existsById(id)) return ResponseEntity.notFound().build();
        String username = body.get("username");
        if (userRepo.existsByUsername(username)) {
            return ResponseEntity.badRequest().body(Map.of("error", "用户名已存在"));
        }
        SysUser user = new SysUser();
        user.setTenantId(id);
        user.setUsername(username);
        user.setPasswordHash(encoder.encode(body.getOrDefault("password", "123456")));
        user.setRealName(body.get("realName"));
        user.setPhone(body.get("phone"));
        user.setEmail(body.get("email"));
        user = userRepo.save(user);
        final Long savedUserId = user.getId();

        // Assign role if provided
        String roleCode = body.getOrDefault("roleCode", "HR_MANAGER");
        roleRepo.findByRoleCode(roleCode).ifPresent(role -> {
            em.createNativeQuery("INSERT INTO sys_user_role (user_id, role_id) VALUES (:u, :r)")
              .setParameter("u", savedUserId).setParameter("r", role.getId()).executeUpdate();
        });

        return ResponseEntity.ok(user);
    }

    // Get roles for a tenant
    @GetMapping("/{id}/roles")
    public List<SysRole> getRoles(@PathVariable Long id) {
        List<SysRole> roles = new ArrayList<>(roleRepo.findByTenantIdIsNull()); // global roles
        roles.addAll(roleRepo.findByTenantId(id));
        return roles;
    }
}
