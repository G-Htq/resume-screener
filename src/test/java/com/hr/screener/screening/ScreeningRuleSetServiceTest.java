package com.hr.screener.screening;

import com.hr.screener.position.Position;
import com.hr.screener.position.PositionRepository;
import com.hr.screener.tenant.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 筛选规则版本服务测试：版本单调递增、权重校验、发布归档、唯一 PUBLISHED 不变式。
 */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(ScreeningRuleSetService.class)
class ScreeningRuleSetServiceTest {

    @Autowired
    private ScreeningRuleSetService ruleSetService;

    @Autowired
    private ScreeningRuleSetRepository ruleSets;

    @Autowired
    private PositionRepository positions;

    private Long positionId;

    @BeforeEach
    void setup() {
        TenantContext.setTenantId(7L);
        Position p = new Position();
        p.setPositionCode("P-001");
        p.setPositionName("Java 工程师");
        p.setJobFamily("TECH");
        p.setLifecycleStatus("ACTIVE");
        positionId = positions.save(p).getId();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    @Test
    void createDraftAssignsVersionOneWhenNoPriorRules() {
        ScreeningRuleSet draft = newDraft(positionId, 0.2, 0.3, 0.4, 0.1);
        ScreeningRuleSet saved = ruleSetService.createDraft(draft);

        assertEquals(1, saved.getVersion());
        assertEquals("DRAFT", saved.getStatus());
        assertEquals(positionId, saved.getPositionId());
    }

    @Test
    void createDraftRejectsInvalidWeightSum() {
        ScreeningRuleSet draft = newDraft(positionId, 0.5, 0.3, 0.4, 0.1); // 和 = 1.3
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ruleSetService.createDraft(draft));
        assertTrue(ex.getMessage().contains("权重之和必须为 1.0"));
    }

    @Test
    void createDraftRejectsWeightSumBelowOne() {
        ScreeningRuleSet draft = newDraft(positionId, 0.1, 0.1, 0.1, 0.1); // 和 = 0.4
        assertThrows(IllegalArgumentException.class, () -> ruleSetService.createDraft(draft));
    }

    @Test
    void createDraftAcceptsWeightSumWithinTolerance() {
        // 1.0005 距 1.0 误差 0.0005，远在容忍范围 0.001 内
        ScreeningRuleSet draft = newDraft(positionId, 0.25, 0.25, 0.25, 0.2505);
        ScreeningRuleSet saved = ruleSetService.createDraft(draft);
        assertEquals(1, saved.getVersion());
    }

    @Test
    void createDraftRejectsNonexistentPosition() {
        ScreeningRuleSet draft = newDraft(99999L, 0.2, 0.3, 0.4, 0.1);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ruleSetService.createDraft(draft));
        assertEquals("岗位不存在", ex.getMessage());
    }

    @Test
    void createDraftForGenericRuleUsesNullPositionId() {
        ScreeningRuleSet draft = newDraft(null, 0.25, 0.25, 0.25, 0.25);
        ScreeningRuleSet saved = ruleSetService.createDraft(draft);

        assertNull(saved.getPositionId());
        assertEquals(1, saved.getVersion());
    }

    @Test
    void versionMonotonicallyIncreasesPerPosition() {
        // v1
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        assertEquals(1, v1.getVersion());

        // v2
        ScreeningRuleSet v2 = ruleSetService.createDraft(newDraft(positionId, 0.25, 0.25, 0.25, 0.25));
        assertEquals(2, v2.getVersion());

        // v3
        ScreeningRuleSet v3 = ruleSetService.createDraft(newDraft(positionId, 0.5, 0.2, 0.2, 0.1));
        assertEquals(3, v3.getVersion());
    }

    @Test
    void publishArchivesPriorPublishedVersion() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ScreeningRuleSet v1Published = ruleSetService.publish(v1.getId(), 100L);
        assertEquals("PUBLISHED", v1Published.getStatus());
        assertNotNull(v1Published.getPublishedAt());
        assertNotNull(v1Published.getValidFrom());
        assertEquals(100L, v1Published.getPublishedBy());

        // v2 发布后 v1 自动归档
        ScreeningRuleSet v2 = ruleSetService.createDraft(newDraft(positionId, 0.25, 0.25, 0.25, 0.25));
        ScreeningRuleSet v2Published = ruleSetService.publish(v2.getId(), 101L);

        ScreeningRuleSet v1After = ruleSets.findById(v1.getId()).orElseThrow();
        assertEquals("ARCHIVED", v1After.getStatus());
        assertNotNull(v1After.getValidTo());
        assertEquals("PUBLISHED", v2Published.getStatus());
    }

    @Test
    void publishRejectsNonDraftRule() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);

        // 已发布的不能再发布
        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> ruleSetService.publish(v1.getId(), 100L));
        assertTrue(ex.getMessage().contains("只有草拟状态的规则可以发布"));
    }

    @Test
    void publishPreservesOnlyOneActivePublishedPerPosition() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);

        ScreeningRuleSet v2 = ruleSetService.createDraft(newDraft(positionId, 0.25, 0.25, 0.25, 0.25));
        ruleSetService.publish(v2.getId(), 101L);

        ScreeningRuleSet v3 = ruleSetService.createDraft(newDraft(positionId, 0.3, 0.3, 0.2, 0.2));
        ruleSetService.publish(v3.getId(), 102L);

        List<ScreeningRuleSet> published = ruleSets
                .findByTenantIdAndPositionIdAndStatusOrderByVersionDesc(7L, positionId, "PUBLISHED");
        assertEquals(1, published.size());
        assertEquals(3, published.get(0).getVersion());
    }

    @Test
    void publishGenericRuleArchivesPriorGenericPublishedOnly() {
        // 通用规则（positionId=null）的发布不应影响岗位规则
        ScreeningRuleSet genericV1 = ruleSetService.createDraft(newDraft(null, 0.25, 0.25, 0.25, 0.25));
        ruleSetService.publish(genericV1.getId(), 100L);

        ScreeningRuleSet posV1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(posV1.getId(), 101L);

        // 发布通用规则 v2，岗位规则不受影响
        ScreeningRuleSet genericV2 = ruleSetService.createDraft(newDraft(null, 0.4, 0.3, 0.2, 0.1));
        ruleSetService.publish(genericV2.getId(), 102L);

        List<ScreeningRuleSet> genericPublished = ruleSets
                .findByTenantIdAndPositionIdIsNullAndStatusOrderByVersionDesc(7L, "PUBLISHED");
        assertEquals(1, genericPublished.size());
        assertEquals(2, genericPublished.get(0).getVersion());

        List<ScreeningRuleSet> posPublished = ruleSets
                .findByTenantIdAndPositionIdAndStatusOrderByVersionDesc(7L, positionId, "PUBLISHED");
        assertEquals(1, posPublished.size());
        assertEquals(1, posPublished.get(0).getVersion());
    }

    @Test
    void archivePublishedRuleSetsStatusToArchived() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);

        ScreeningRuleSet archived = ruleSetService.archive(v1.getId());
        assertEquals("ARCHIVED", archived.getStatus());
        assertNotNull(archived.getValidTo());
    }

    @Test
    void archiveIsIdempotent() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);

        ruleSetService.archive(v1.getId());
        // 再次归档不应抛异常
        ScreeningRuleSet archivedAgain = ruleSetService.archive(v1.getId());
        assertEquals("ARCHIVED", archivedAgain.getStatus());
    }

    @Test
    void archiveRejectsDraftRule() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        assertThrows(IllegalStateException.class, () -> ruleSetService.archive(v1.getId()));
    }

    @Test
    void deleteDraftRemovesRule() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.deleteDraft(v1.getId());
        assertFalse(ruleSets.findById(v1.getId()).isPresent());
    }

    @Test
    void deleteDraftRejectsPublishedRule() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);
        assertThrows(IllegalStateException.class, () -> ruleSetService.deleteDraft(v1.getId()));
    }

    @Test
    void deleteDraftRejectsArchivedRule() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);
        ruleSetService.archive(v1.getId());
        assertThrows(IllegalStateException.class, () -> ruleSetService.deleteDraft(v1.getId()));
    }

    @Test
    void findActivePublishedByPositionReturnsLatestVersion() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(v1.getId(), 100L);

        ScreeningRuleSet v2 = ruleSetService.createDraft(newDraft(positionId, 0.25, 0.25, 0.25, 0.25));
        ruleSetService.publish(v2.getId(), 101L);

        Optional<ScreeningRuleSet> active = ruleSetService.findActivePublishedByPosition(positionId);
        assertTrue(active.isPresent());
        assertEquals(2, active.get().getVersion());
    }

    @Test
    void listByPositionReturnsVersionsDescending() {
        ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));   // v1
        ruleSetService.createDraft(newDraft(positionId, 0.25, 0.25, 0.25, 0.25)); // v2
        ruleSetService.createDraft(newDraft(positionId, 0.3, 0.3, 0.2, 0.2));    // v3

        List<ScreeningRuleSet> list = ruleSetService.listByPosition(positionId);
        assertEquals(3, list.size());
        assertEquals(3, list.get(0).getVersion());
        assertEquals(2, list.get(1).getVersion());
        assertEquals(1, list.get(2).getVersion());
    }

    @Test
    void listGenericReturnsOnlyGenericPublished() {
        // 通用规则未发布时不应出现在 listGeneric（只列 PUBLISHED）
        ScreeningRuleSet genericDraft = ruleSetService.createDraft(newDraft(null, 0.25, 0.25, 0.25, 0.25));
        ScreeningRuleSet posV1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));
        ruleSetService.publish(posV1.getId(), 100L); // 发布岗位规则不应影响 generic 列表
        assertTrue(ruleSetService.listGeneric().isEmpty());

        // 发布通用规则后才出现
        ruleSetService.publish(genericDraft.getId(), 101L);

        List<ScreeningRuleSet> genericList = ruleSetService.listGeneric();
        assertEquals(1, genericList.size());
        assertNull(genericList.get(0).getPositionId());
        assertEquals("PUBLISHED", genericList.get(0).getStatus());
    }

    @Test
    void operationsRejectMissingTenantContext() {
        TenantContext.clear();
        ScreeningRuleSet draft = newDraft(positionId, 0.2, 0.3, 0.4, 0.1);
        assertThrows(IllegalStateException.class, () -> ruleSetService.createDraft(draft));
    }

    @Test
    void operationsRejectCrossTenantAccess() {
        ScreeningRuleSet v1 = ruleSetService.createDraft(newDraft(positionId, 0.2, 0.3, 0.4, 0.1));

        // 切换租户后无法访问
        TenantContext.setTenantId(99L);
        assertThrows(IllegalArgumentException.class, () -> ruleSetService.publish(v1.getId(), 100L));
        assertThrows(IllegalArgumentException.class, () -> ruleSetService.archive(v1.getId()));
        assertThrows(IllegalArgumentException.class, () -> ruleSetService.deleteDraft(v1.getId()));
    }

    private ScreeningRuleSet newDraft(Long positionId, double wEdu, double wExp, double wSkill, double wOther) {
        ScreeningRuleSet r = new ScreeningRuleSet();
        r.setPositionId(positionId);
        r.setMinEducation("本科");
        r.setMinWorkYears(3);
        r.setMaxWorkYears(10);
        r.setMustHaveSkills("Java,Spring");
        r.setNiceToHaveSkills("Kubernetes");
        r.setKeywords("Java");
        r.setMinAge(22);
        r.setMaxAge(45);
        r.setWeightEducation(wEdu);
        r.setWeightExperience(wExp);
        r.setWeightSkills(wSkill);
        r.setWeightOther(wOther);
        return r;
    }
}
