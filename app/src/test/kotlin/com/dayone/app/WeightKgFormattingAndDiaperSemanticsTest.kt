package com.dayone.app

import com.dayone.app.domain.formatter.formatWeightGramsAndKg
import com.dayone.app.domain.formatter.formatWeightKg
import com.dayone.app.domain.formatter.formatWeightKgCompact
import com.dayone.app.ui.dayentry.DayEntryUiState
import com.dayone.app.ui.dayentry.diaperCountStateDescription
import com.dayone.app.ui.util.GreekFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class WeightKgFormattingAndDiaperSemanticsTest {

    @Test
    fun `formatWeightKg rounds 3675g to 3,68 kg without float truncation`() {
        assertEquals("3,68 kg", formatWeightKg(3675f))
        assertEquals("3,68kg", formatWeightKgCompact(3675f))
        assertEquals("3.675 g (3,68 kg)", formatWeightGramsAndKg(3675f))

        assertEquals("3,68 kg", GreekFormatters.formatWeightKg(3675f))
        assertEquals("3,68kg", GreekFormatters.formatWeightKgCompact(3675f))
        assertEquals("3.675 g (3,68 kg)", GreekFormatters.formatWeightGramsAndKg(3675f))
    }

    @Test
    fun `formatWeightKg uses half-up decimal rounding across edge cases`() {
        assertEquals("3,46 kg", formatWeightKg(3455f))
        assertEquals("3,43 kg", formatWeightKg(3425f))
        assertEquals("0,26 kg", formatWeightKg(255f))
        assertEquals("4,00 kg", formatWeightKg(3995f))

        assertEquals("3,67 kg", formatWeightKg(3674f))
        assertEquals("3,68 kg", formatWeightKg(3676f))
        assertEquals("3,45 kg", formatWeightKg(3450f))
        assertEquals("0,25 kg", formatWeightKg(250f))
        assertEquals("25,00 kg", formatWeightKg(25000f))

        assertEquals("3,46kg", GreekFormatters.formatWeightKgCompact(3455f))
        assertEquals("4,00kg", GreekFormatters.formatWeightKgCompact(3995f))
        assertEquals("3,67kg", GreekFormatters.formatWeightKgCompact(3674f))
    }

    @Test
    fun `formatWeight handles zero and non-finite inputs cleanly`() {
        assertEquals("0,00 kg", formatWeightKg(0f))
        assertEquals("0,00 kg", formatWeightKg(Float.NaN))
        assertEquals("0,00 kg", formatWeightKg(Float.POSITIVE_INFINITY))
        assertEquals("0,00 kg", formatWeightKg(Float.NEGATIVE_INFINITY))
        assertEquals("0,00kg", formatWeightKgCompact(Float.NaN))
        assertEquals("0 g (0,00 kg)", formatWeightGramsAndKg(Float.NaN))
    }

    @Test
    fun `DayEntryUiState previewWeightKgLabel formats rounded kg accurately`() {
        val date = LocalDate.of(2026, 12, 20)

        assertEquals("3,68 kg", DayEntryUiState(date = date, weightGramsText = "3675").previewWeightKgLabel)
        assertEquals("3,68 kg", DayEntryUiState(date = date, weightGramsText = "3675,0").previewWeightKgLabel)
        assertEquals("3,68 kg", DayEntryUiState(date = date, weightGramsText = "3674,6").previewWeightKgLabel)
        assertEquals("3,67 kg", DayEntryUiState(date = date, weightGramsText = "3674").previewWeightKgLabel)

        assertNull(DayEntryUiState(date = date, weightGramsText = "").previewWeightKgLabel)
        assertNull(DayEntryUiState(date = date, weightGramsText = "0").previewWeightKgLabel)
        assertNull(DayEntryUiState(date = date, weightGramsText = "abc").previewWeightKgLabel)
    }

    @Test
    fun `diaperCountStateDescription preserves Greek accessibility status text`() {
        assertEquals("Καμία καταχώρηση", diaperCountStateDescription(0))
        assertEquals("Έγινε αλλαγή (1)", diaperCountStateDescription(1))
        assertEquals("Έγινε αλλαγή (10)", diaperCountStateDescription(10))
    }
}
