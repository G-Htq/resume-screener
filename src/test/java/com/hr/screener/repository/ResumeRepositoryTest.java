package com.hr.screener.repository;

import com.hr.screener.entity.LifecycleStatus;
import com.hr.screener.entity.Resume;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
class ResumeRepositoryTest {

    @Autowired
    private ResumeRepository resumes;

    @Test
    void ordinaryTenantLookupDoesNotReturnSoftDeletedResume() {
        Resume deleted = new Resume();
        deleted.setTenantId(7L);
        deleted.setFileName("deleted.pdf");
        deleted.setStatus("PARSED");
        deleted.setLifecycleStatus(LifecycleStatus.DELETED);
        deleted = resumes.saveAndFlush(deleted);

        assertTrue(resumes.findByIdAndTenantId(deleted.getId(), 7L).isEmpty());
        assertTrue(resumes.findByIdAndTenantIdIncludingDeleted(deleted.getId(), 7L).isPresent());
    }

    @Test
    void parsedResumeLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "李四", "13900000000", "b@example.com", "B大学");

        assertEquals(List.of(active.getId()), resumes.findByTenantIdAndStatus(7L, "PARSED")
                .stream().map(Resume::getId).toList());
    }

    @Test
    void globalParsedLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "李四", "13900000000", "b@example.com", "B大学");

        assertEquals(List.of(active.getId()), resumes.findByStatus("PARSED")
                .stream().map(Resume::getId).toList());
    }

    @Test
    void globalNameLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "张三", "13900000000", "b@example.com", "B大学");

        assertEquals(List.of(active.getId()), resumes.findByCandidateNameContainingIgnoreCase("张")
                .stream().map(Resume::getId).toList());
    }

    @Test
    void phoneDedupLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "张三", "13800000000", "a@example.com", "A大学");

        assertEquals(List.of(active.getId()), resumes
                .findByTenantIdAndCandidateNameAndPhone(7L, "张三", "13800000000")
                .stream().map(Resume::getId).toList());
    }

    @Test
    void emailDedupLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "张三", "13900000000", "a@example.com", "B大学");

        assertEquals(List.of(active.getId()), resumes
                .findByTenantIdAndCandidateNameAndEmail(7L, "张三", "a@example.com")
                .stream().map(Resume::getId).toList());
    }

    @Test
    void schoolDedupLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "张三", "13900000000", "b@example.com", "A大学");

        assertEquals(List.of(active.getId()), resumes
                .findByTenantIdAndCandidateNameAndSchool(7L, "张三", "A大学")
                .stream().map(Resume::getId).toList());
    }

    @Test
    void nameDedupLookupDoesNotReturnSoftDeletedResume() {
        Resume active = saveResume(LifecycleStatus.ACTIVE, "张三", "13800000000", "a@example.com", "A大学");
        saveResume(LifecycleStatus.DELETED, "张三", "13900000000", "b@example.com", "B大学");

        assertEquals(List.of(active.getId()), resumes
                .findByTenantIdAndCandidateNameContainingIgnoreCase(7L, "张")
                .stream().map(Resume::getId).toList());
    }

    private Resume saveResume(LifecycleStatus lifecycleStatus, String name, String phone,
                              String email, String school) {
        Resume resume = new Resume();
        resume.setTenantId(7L);
        resume.setFileName(name + ".pdf");
        resume.setStatus("PARSED");
        resume.setLifecycleStatus(lifecycleStatus);
        resume.setCandidateName(name);
        resume.setPhone(phone);
        resume.setEmail(email);
        resume.setSchool(school);
        return resumes.saveAndFlush(resume);
    }
}
