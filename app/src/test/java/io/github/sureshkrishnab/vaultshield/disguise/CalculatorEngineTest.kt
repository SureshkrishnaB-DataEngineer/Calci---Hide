package io.github.sureshkrishnab.vaultshield.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalculatorEngineTest {

    @Test
    fun basicArithmetic_respectsPrecedence() {
        val result = CalculatorEngine.evaluate("2+3×4−10÷2") as CalculatorEngine.EvalResult.Value
        assertEquals("9", result.formatted)
    }

    @Test
    fun parenthesesAndImplicitMultiplication() {
        val result = CalculatorEngine.evaluate("2(3+4)^2") as CalculatorEngine.EvalResult.Value
        assertEquals("98", result.formatted)
    }

    @Test
    fun scientificFunctions_degreesAndLogs() {
        val sin90 = CalculatorEngine.evaluate("sin(90)") as CalculatorEngine.EvalResult.Value
        assertEquals(1.0, sin90.numericValue, 1e-6)

        val sqrt144 = CalculatorEngine.evaluate("√(144)") as CalculatorEngine.EvalResult.Value
        assertEquals("12", sqrt144.formatted)

        val log100 = CalculatorEngine.evaluate("log(100)") as CalculatorEngine.EvalResult.Value
        assertEquals("2", log100.formatted)

        val fact5 = CalculatorEngine.evaluate("5!") as CalculatorEngine.EvalResult.Value
        assertEquals("120", fact5.formatted)
    }

    @Test
    fun percentageEvaluation() {
        val result = CalculatorEngine.evaluate("200×15%") as CalculatorEngine.EvalResult.Value
        assertEquals("30", result.formatted)
    }

    @Test
    fun divisionByZero_returnsError() {
        val result = CalculatorEngine.evaluate("42÷0")
        assertTrue(result is CalculatorEngine.EvalResult.Error)
    }

    @Test
    fun extractCandidatePin_onlyPureDigitStrings() {
        assertEquals("2580", CalculatorEngine.extractCandidatePin("2580"))
        assertNull(CalculatorEngine.extractCandidatePin("123"))
        assertNull(CalculatorEngine.extractCandidatePin("25+80"))
        assertNull(CalculatorEngine.extractCandidatePin("12.34"))
    }
}
