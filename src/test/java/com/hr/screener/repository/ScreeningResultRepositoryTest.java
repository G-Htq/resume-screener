package com.hr.screener.repository;

import com.hr.screener.entity.LifecycleStatus;
import com.hr.screener.entity.Resume;
import com.hr.screener.entity.ScreeningResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ScreeningResultRepositoryTest {

    @Autowired
    private ResumeRepository resumes;

    @Autowired
    private ScreeningResultRepository results;

    @Test
    void businessQueriesHideResultsBelongingToDeletedResumes() {
        Resume deleted = new Resume();
        deleted.setTenantId(7L);
        deleted.setFileName("deleted.pdf");
        deleted.setStatus("PARSED");
        deleted.setLifecycleStatus(LifecycleStatus.DELETED);
        deleted = resumes.saveAndFlush(deleted);

        ScreeningResult result = new ScreeningResult();
        result.setTenantId(7L);
        result.setResume(deleted);
        result.setTotalScore(88);
        results.saveAndFlush(result);

        assertTrue(results.findByTenantId(7L).isEmpty());
        assertTrue(results.findByTenantIdOrderByTotalScoreDesc(7L).isEmpty());
        assertTrue(results.findByResumeIdAndTenantId(deleted.getId(), 7L).isEmpty());
    }
}
