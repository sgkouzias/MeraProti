package com.dayone.app

import com.dayone.app.domain.formatter.BabyTitleFormatter
import com.dayone.app.domain.model.BabyGender
import com.dayone.app.domain.model.BabyProfile
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class BabyTitleFormatterTest {

    @Test
    fun `formats boy names in Greek genitive accurately`() {
        assertEquals("Ημερολόγιο του Νίκου", BabyTitleFormatter.formatCalendarTitle("Νίκος", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Αλέξανδρου", BabyTitleFormatter.formatCalendarTitle("Αλέξανδρος", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Μάρκου", BabyTitleFormatter.formatCalendarTitle("Μάρκος", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Σπύρου", BabyTitleFormatter.formatCalendarTitle("Σπύρος", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Γιάννη", BabyTitleFormatter.formatCalendarTitle("Γιάννης", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Δημήτρη", BabyTitleFormatter.formatCalendarTitle("Δημήτρης", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Κώστα", BabyTitleFormatter.formatCalendarTitle("Κώστας", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Λουκά", BabyTitleFormatter.formatCalendarTitle("Λουκάς", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Πάρι", BabyTitleFormatter.formatCalendarTitle("Πάρις", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Ιάσωνα", BabyTitleFormatter.formatCalendarTitle("Ιάσων", BabyGender.BOY))
        assertEquals("Ημερολόγιο του ΝΙΚΟΥ", BabyTitleFormatter.formatCalendarTitle("ΝΙΚΟΣ", BabyGender.BOY))
        assertEquals(
            "Ημερολόγιο του Γιάννη Μάριου",
            BabyTitleFormatter.formatCalendarTitle("Γιάννης Μάριος", BabyGender.BOY),
        )
        assertEquals(
            "Ημερολόγιο του Νίκου-Πέτρου",
            BabyTitleFormatter.formatCalendarTitle("Νίκος-Πέτρος", BabyGender.BOY),
        )
        assertEquals("Ημερολόγιο του Γιώργου", BabyTitleFormatter.formatCalendarTitle("Γιώργου", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Εμμανουήλ", BabyTitleFormatter.formatCalendarTitle("Εμμανουήλ", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Ραφαήλ", BabyTitleFormatter.formatCalendarTitle("Ραφαήλ", BabyGender.BOY))
        assertEquals("Ημερολόγιο του Leo", BabyTitleFormatter.formatCalendarTitle("Leo", BabyGender.BOY))
    }

    @Test
    fun `formats girl names in Greek genitive accurately`() {
        assertEquals("Ημερολόγιο της Μαρίας", BabyTitleFormatter.formatCalendarTitle("Μαρία", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Ελένης", BabyTitleFormatter.formatCalendarTitle("Ελένη", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Ζωής", BabyTitleFormatter.formatCalendarTitle("Ζωή", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Μυρτώς", BabyTitleFormatter.formatCalendarTitle("Μυρτώ", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της ΜΑΡΙΑΣ", BabyTitleFormatter.formatCalendarTitle("ΜΑΡΙΑ", BabyGender.GIRL))
        assertEquals(
            "Ημερολόγιο της Άννας-Μαρίας",
            BabyTitleFormatter.formatCalendarTitle("Άννα-Μαρία", BabyGender.GIRL),
        )
        assertEquals(
            "Ημερολόγιο της Μαρίας Ελένης",
            BabyTitleFormatter.formatCalendarTitle("Μαρία Ελένη", BabyGender.GIRL),
        )
        assertEquals("Ημερολόγιο της Μαρίας", BabyTitleFormatter.formatCalendarTitle("Μαρίας", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Ελισάβετ", BabyTitleFormatter.formatCalendarTitle("Ελισάβετ", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Βίκυ", BabyTitleFormatter.formatCalendarTitle("Βίκυ", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Μαριλού", BabyTitleFormatter.formatCalendarTitle("Μαριλού", BabyGender.GIRL))
        assertEquals("Ημερολόγιο της Emma", BabyTitleFormatter.formatCalendarTitle("Emma", BabyGender.GIRL))
    }

    @Test
    fun `handles missing name missing gender whitespace and single char safely`() {
        assertEquals(BabyTitleFormatter.DEFAULT_TITLE, BabyTitleFormatter.formatCalendarTitle(null))
        assertEquals(BabyTitleFormatter.DEFAULT_TITLE, BabyTitleFormatter.formatCalendarTitle("", BabyGender.BOY))
        assertEquals(BabyTitleFormatter.DEFAULT_TITLE, BabyTitleFormatter.formatCalendarTitle("   ", BabyGender.GIRL))
        assertEquals(BabyTitleFormatter.DEFAULT_TITLE, BabyTitleFormatter.formatCalendarTitle("", null))
        assertEquals(
            "Ημερολόγιο • Αλέξης",
            BabyTitleFormatter.formatCalendarTitle("  Αλέξης  ", null),
        )
        assertEquals(
            "Ημερολόγιο του Νίκου",
            BabyTitleFormatter.formatCalendarTitle(
                BabyProfile(
                    name = "  Νίκος  ",
                    gender = BabyGender.BOY,
                    birthDate = LocalDate.of(2026, 12, 1),
                    isOnboardingCompleted = true,
                ),
            ),
        )
        assertEquals("Ημερολόγιο του Α", BabyTitleFormatter.formatCalendarTitle("Α", BabyGender.BOY))
        assertEquals("Ημερολόγιο της Α", BabyTitleFormatter.formatCalendarTitle("Α", BabyGender.GIRL))
    }

    @Test
    fun `inflects Greek names to genitive when gender is omitted with safe fallback`() {
        assertEquals("Μαρίας", BabyTitleFormatter.inflectGreekNameToGenitive("Μαρία", null))
        assertEquals("Ελένης", BabyTitleFormatter.inflectGreekNameToGenitive("Ελένη", null))
        assertEquals("Νίκου", BabyTitleFormatter.inflectGreekNameToGenitive("Νίκος", null))
        assertEquals("Γιάννη", BabyTitleFormatter.inflectGreekNameToGenitive("Γιάννης", null))
        assertEquals("Emma", BabyTitleFormatter.inflectGreekNameToGenitive("Emma", null))
        assertEquals("Ελισάβετ", BabyTitleFormatter.inflectGreekNameToGenitive("Ελισάβετ", null))
    }
}
