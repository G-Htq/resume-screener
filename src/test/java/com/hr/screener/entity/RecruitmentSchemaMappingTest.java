package com.hr.screener.entity;

import jakarta.persistence.Column;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecruitmentSchemaMappingTest {

    @Test
    void yearAndMonthMappingsMatchPublishedRecruitmentSchema() throws Exception {
        assertColumnName(ManpowerPlan.class, "year", "\"year\"");
        assertColumnName(ManpowerPlan.class, "month", "\"month\"");
        assertColumnName(RecruitmentPlan.class, "year", "\"year\"");
        assertColumnName(RecruitmentPlan.class, "month", "\"month\"");
    }

    private void assertColumnName(Class<?> entityType, String fieldName, String expected) throws Exception {
        Column column = entityType.getDeclaredField(fieldName).getAnnotation(Column.class);
        assertEquals(expected, column.name());
    }
}
