package com.hr.screener;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:context_test;DB_CLOSE_DELAY=-1;MODE=PostgreSQL",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.flyway.enabled=false"
})
class ApplicationContextTest {
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void applicationContextLoadsWithAllRepositoriesAndControllers() {
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from hr_manpower_plan", Integer.class));
        assertEquals(0, jdbcTemplate.queryForObject("select count(*) from hr_recruitment_plan", Integer.class));
    }
}
