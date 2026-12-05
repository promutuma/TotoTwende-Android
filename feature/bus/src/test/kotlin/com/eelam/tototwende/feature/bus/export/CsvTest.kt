package com.eelam.tototwende.feature.bus.export

import org.junit.Assert.assertEquals
import org.junit.Test

class CsvTest {
    @Test
    fun quotesOnlyWhenNeeded() {
        val csv = Csv(listOf("a", "b", "c"))
        csv.row("plain", "has,comma", "say \"hi\"\nnext")
        assertEquals("a,b,c\r\nplain,\"has,comma\",\"say \"\"hi\"\"\nnext\"\r\n", csv.toString())
    }

    @Test
    fun numbersAreLocaleIndependentAndTrimmed() {
        assertEquals("3.5", Csv.cell(3.5))
        assertEquals("-1.292123", Csv.cell(-1.2921234))
        assertEquals("4", Csv.cell(4.0))
        assertEquals("", Csv.cell(null))
        assertEquals("true", Csv.cell(true))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWrongColumnCount() {
        Csv(listOf("a", "b")).row("only one")
    }
}
