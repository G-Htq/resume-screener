package com.hr.screener.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hr.screener.Application;
import com.hr.screener.entity.SysRole;
import com.hr.screener.entity.SysTenant;
import com.hr.screener.entity.SysUser;
import com.hr.screener.repository.SysRoleRepository;
import com.hr.screener.repository.SysTenantRepository;
import com.hr.screener.repository.SysUserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(classes = Application.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:auth_routing_test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
@AutoConfigureMockMvc
class AuthAndSpaRoutingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private SysTenantRepository tenantRepository;
    @Autowired
    private SysUserRepository userRepository;
    @Autowired
    private SysRoleRepository roleRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void invalidTokenReturnsUnauthorizedSoFrontendCanClearIt() throws Exception {
        mockMvc.perform(get("/api/jobs")
                        .header("Authorization", "Bearer expired-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"));
    }

    @Test
    void integrationTaskManagementRequiresLogin() throws Exception {
        mockMvc.perform(get("/api/integration/sync-tasks"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void viewerCannotReadIntegrationConnectors() throws Exception {
        String token = loginAs("HR_VIEWER");

        mockMvc.perform(get("/api/connectors")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden());
    }

    @Test
    void dashboardRouteFallsBackToSpaIndex() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/index.html"));
    }

    private String loginAs(String roleCode) throws Exception {
        String suffix = Long.toUnsignedString(System.nanoTime());

        SysTenant tenant = new SysTenant();
        tenant.setTenantCode("auth-" + suffix);
        tenant.setTenantName("Auth Test " + suffix);
        tenant = tenantRepository.saveAndFlush(tenant);

        SysUser user = new SysUser();
        user.setTenantId(tenant.getId());
        user.setUsername("viewer-" + suffix);
        user.setPasswordHash(new BCryptPasswordEncoder().encode("test-password"));
        user.setStatus("ACTIVE");
        user = userRepository.saveAndFlush(user);

        SysRole role = new SysRole();
        role.setTenantId(tenant.getId());
        role.setRoleCode(roleCode);
        role.setRoleName(roleCode);
        role = roleRepository.saveAndFlush(role);

        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)",
                user.getId(), role.getId());

        String response = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user.getUsername()
                                + "\",\"password\":\"test-password\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }
}
