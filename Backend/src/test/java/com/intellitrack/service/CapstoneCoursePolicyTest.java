package com.intellitrack.service;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CapstoneCoursePolicyTest {
    @Test void validatesCodeAndNameTogether(){
        assertEquals("IT332",CapstoneCoursePolicy.code(" it332 "));
        assertEquals("Capstone and Research 1",CapstoneCoursePolicy.name("IT332","Capstone  1"));
        assertEquals("Capstone and Research 1",CapstoneCoursePolicy.name("IT332"," capstone And Research  1 "));
        assertEquals("Capstone and Research 2",CapstoneCoursePolicy.name("IT411","Capstone 2"));
        assertEquals("Capstone and Research 2",CapstoneCoursePolicy.name("IT411","Capstone and Research 2"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.name("IT332","Capstone and Research 2"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.code("IT322"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.name("IT411","Capstone 1"));
    }
    @Test void rejectsWrongSectionConventionWithoutMerging(){
        assertDoesNotThrow(()->CapstoneCoursePolicy.section("IT332","2026-2027 / 1","G02"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.section("IT332","2026-2027 / 1","G2"));
        assertDoesNotThrow(()->CapstoneCoursePolicy.section("IT411","2026-2027 / 1","G2"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.section("IT411","2026-2027 / 1","G02"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.section("IT332","2026-2027 / 1","G00"));
    }
    @Test void coordinatorsCanAddOtherSubjectsButCapstoneTyposAreCaught(){
        assertEquals("CS101",CapstoneCoursePolicy.code(" cs101 "));
        assertEquals("Introduction to Computing",CapstoneCoursePolicy.name("CS101"," Introduction  to Computing "));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.name("CS101"," "));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.code("IT441"));
        assertThrows(IllegalArgumentException.class,()->CapstoneCoursePolicy.code("!"));
        // Other subjects have no on/off-semester naming rule; any non-blank section name is fine.
        assertDoesNotThrow(()->CapstoneCoursePolicy.section("CS101","2026-2027 / 1","Block A"));
        assertFalse(CapstoneCoursePolicy.offSemester("CS101","2026-2027 / 2"));
    }
    @Test void semesterCycleCrossesSchoolYears(){
        assertFalse(CapstoneCoursePolicy.offSemester("IT332","2025-2026 / 2"));
        assertFalse(CapstoneCoursePolicy.offSemester("IT411","2026-2027 / 1"));
        assertTrue(CapstoneCoursePolicy.offSemester("IT332","2026-2027 / 1"));
        assertTrue(CapstoneCoursePolicy.offSemester("IT411","2026-2027 / 2"));
    }
}
