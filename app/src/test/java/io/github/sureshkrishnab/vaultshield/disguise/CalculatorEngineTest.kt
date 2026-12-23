package io.github.sureshkrishnab.vaultshield.disguise

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI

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
    fun scientificFunctions_degreesRadiansAndLogs() {
        val sin90Deg = CalculatorEngine.evaluate("sin(90)", useRadians = false) as CalculatorEngine.EvalResult.Value
        assertEquals(1.0, sin90Deg.numericValue, 1e-6)

        val sinPiHalfRad = CalculatorEngine.evaluate("sin(${PI / 2.0})", useRadians = true) as CalculatorEngine.EvalResult.Value
        assertEquals(1.0, sinPiHalfRad.numericValue, 1e-6)

        val cos0Rad = CalculatorEngine.evaluate("cos(0)", useRadians = true) as CalculatorEngine.EvalResult.Value
        assertEquals(1.0, cos0Rad.numericValue, 1e-6)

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
    fun extractCandidatePin_only6To12PureDigitStrings() {
        assertNull(CalculatorEngine.extractCandidatePin("123"))
        assertNull(CalculatorEngine.extractCandidatePin("2580"))
        assertEquals("258091", CalculatorEngine.extractCandidatePin("258091"))
        assertEquals("123456789012", CalculatorEngine.extractCandidatePin("123456789012"))
        assertNull(CalculatorEngine.extractCandidatePin("1234567890123"))
        assertNull(CalculatorEngine.extractCandidatePin("25+809"))
        assertNull(CalculatorEngine.extractCandidatePin("12.345"))
    }
}
