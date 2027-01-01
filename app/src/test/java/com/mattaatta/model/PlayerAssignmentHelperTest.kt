package com.mattaatta.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerAssignmentHelperTest {
    private fun client(
        id: Int,
        name: String,
        inst: String,
        course: String,
        disc: String,
        playerId: String? = null,
        active: Boolean = true
    ) = Client(
        id = id,
        name = name,
        phones = emptyList(),
        institutions = listOf(inst),
        courses = listOf(course),
        courseKeys = listOf("$inst::$course"),
        disciplines = listOf(disc),
        year = "2026",
        examDate = LocalDate.of(2026, 12, 1),
        amountDue = 0.0,
        amountPaid = 0.0,
        results = "",
        phoneReachable = true,
        earphoneConnected = false,
        active = active,
        playerId = playerId
    )

    @Test
    fun detectsConflictWhenSchedulesMatch() {
        val instCourses = mapOf("UEM" to listOf("Informática"), "ISCTE" to listOf("Gestão"))
        val schedules = mapOf(
            "UEM::Informática::Matemática" to "20-12-2026 09:00",
            "ISCTE::Gestão::Estatística" to "20-12-2026 09:00"
        )
        val c1 = client(1, "Ana", "UEM", "Informática", "Matemática", playerId = "p1")
        val c2 = client(2, "Bruno", "ISCTE", "Gestão", "Estatística")

        val conflict = PlayerAssignmentHelper.findScheduleConflict(c2, "p1", listOf(c1, c2), instCourses, schedules)
        assertNotNull(conflict)
        assertEquals(1, conflict?.first?.id)
    }

    @Test
    fun allowsSamePlayerWhenSchedulesDifferOrOtherIsInactive() {
        val instCourses = mapOf("UEM" to listOf("Informática"))
        val schedules = mapOf(
            "UEM::Informática::Matemática" to "20-12-2026 09:00",
            "UEM::Informática::Física" to "21-12-2026 09:00"
        )
        val c1 = client(1, "Ana", "UEM", "Informática", "Matemática", playerId = "p1")
        val c2 = client(2, "Bruno", "UEM", "Informática", "Física")
        val c3 = client(3, "Carlos", "UEM", "Informática", "Matemática", playerId = "p1", active = false)

        assertNull(PlayerAssignmentHelper.findScheduleConflict(c2, "p1", listOf(c1, c2), instCourses, schedules))
        assertNull(PlayerAssignmentHelper.findScheduleConflict(c2, "p1", listOf(c3, c2), instCourses, schedules))
    }

    @Test
    fun ignoresSelfAndBlankSchedules() {
        val instCourses = mapOf("UEM" to listOf("Informática"))
        val c1 = client(1, "Ana", "UEM", "Informática", "Matemática", playerId = "p1")
        assertNull(PlayerAssignmentHelper.findScheduleConflict(c1, "p1", listOf(c1), instCourses, emptyMap()))
    }

    @Test
    fun enforcesSameGenderAndRejectsUnset() {
        org.junit.Assert.assertTrue(PlayerAssignmentHelper.isGenderCompatible(GenderValues.FEMALE, GenderValues.FEMALE))
        org.junit.Assert.assertTrue(PlayerAssignmentHelper.isGenderCompatible(GenderValues.MALE, GenderValues.MALE))
        org.junit.Assert.assertFalse(PlayerAssignmentHelper.isGenderCompatible(GenderValues.FEMALE, GenderValues.MALE))
        org.junit.Assert.assertFalse(PlayerAssignmentHelper.isGenderCompatible(GenderValues.MALE, GenderValues.FEMALE))
        org.junit.Assert.assertFalse(PlayerAssignmentHelper.isGenderCompatible(GenderValues.UNSET, GenderValues.FEMALE))
        org.junit.Assert.assertFalse(PlayerAssignmentHelper.isGenderCompatible(GenderValues.FEMALE, GenderValues.UNSET))
    }

    @Test
    fun enforcesThreeHourGapOnSameDay() {
        val instCourses = mapOf("UEM" to listOf("Informática"))
        val schedules = mapOf(
            "UEM::Informática::A" to "20-12-2026 09:00",
            "UEM::Informática::B" to "20-12-2026 12:00", // exatamente 3h -> conflito
            "UEM::Informática::C" to "20-12-2026 12:01", // > 3h -> permitido
            "UEM::Informática::D" to "20-12-2026 14:00"  // 5h -> permitido
        )
        val c1 = client(1, "Ana", "UEM", "Informática", "A", playerId = "p1")
        val cExact3h = client(2, "Bia", "UEM", "Informática", "B")
        val cJustOver3h = client(3, "Clara", "UEM", "Informática", "C")
        val c5h = client(4, "Diana", "UEM", "Informática", "D")

        assertNotNull(PlayerAssignmentHelper.findScheduleConflict(cExact3h, "p1", listOf(c1, cExact3h), instCourses, schedules))
        assertNull(PlayerAssignmentHelper.findScheduleConflict(cJustOver3h, "p1", listOf(c1, cJustOver3h), instCourses, schedules))
        assertNull(PlayerAssignmentHelper.findScheduleConflict(c5h, "p1", listOf(c1, c5h), instCourses, schedules))
    }
}
