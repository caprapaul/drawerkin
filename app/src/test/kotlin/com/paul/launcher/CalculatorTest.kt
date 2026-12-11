package com.paul.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {
    private fun assertValue(expected: Double, query: String) {
        val actual = evaluate(query)
        assertEquals("evaluate(\"$query\")", expected, actual ?: Double.NaN, 1e-12)
    }

    @Test
    fun precedence() {
        assertValue(14.0, "2+3*4")
        assertValue(20.0, "(2+3)*4")
        assertValue(512.0, "2^3^2")
        assertValue(-4.0, "-2^2")
        assertValue(0.5, "2^-1")
        assertValue(-3.0, "-(3)")
        assertValue(-1.0, "2-3")
        assertValue(1.0, "8/4/2")
    }

    @Test
    fun operatorSymbols() {
        assertValue(42.0, "6×7")
        assertValue(4.0, "8÷2")
        assertValue(6.0, "9−3")
    }

    @Test
    fun decimals() {
        assertValue(0.75, ".5+.25")
        assertValue(3.0, "1,5*2")
        assertValue(25.0, "12.5*2")
    }

    @Test
    fun percent() {
        assertValue(0.5, "50%")
        assertValue(4.0, "50%*8")
        assertValue(20.0, "200*10%")
        assertValue(220.0, "200+10%")
        assertValue(60.0, "80-25%")
        assertValue(1.5, "(100+50)%")
        assertValue(200.2, "200+10%*2")
    }

    @Test
    fun brackets() {
        assertValue(5.0, "(2+3")
        assertValue(10.0, "2*((2+3")
        assertNull(evaluate("2+3)"))
    }

    @Test
    fun nullInput() {
        for (query in listOf("2+", "2 3", "2(3)", "()", "abc", "2+a", "", "  ", "(", "1.2.3", "50%%", "１+１", "٣+1")) {
            assertNull("evaluate(\"$query\")", evaluate(query))
        }
    }

    @Test
    fun calculateGivesNull() {
        for (query in listOf("42", "-5", "(3)", "1/0", "0/0", "10^400", "(-8)^(1/3)", "abc")) {
            assertNull("calculate(\"$query\")", calculate(query))
        }
    }

    @Test
    fun calculateNeedsAnOperatorOrPercent() {
        assertEquals("-4", calculate("-5+1"))
        assertEquals("0.5", calculate("50%"))
        assertEquals("0.5", calculate("2^-1"))
    }

    @Test
    fun calculateFormats() {
        assertEquals("0.3", calculate("0.1+0.2"))
        assertEquals("2.5", calculate("10/4"))
        assertEquals("0.333333333333", calculate("1/3"))
        assertEquals("6", calculate("2*3"))
        assertEquals("1E+20", calculate("10^20"))
        assertEquals("1.5E+20", calculate("1,5*10^20"))
        assertEquals("1E-10", calculate("10^-10"))
        assertEquals("0.000001", calculate("10^-6"))
        assertEquals("0", calculate("0-0"))
        assertEquals("0", calculate("-0*1"))
    }

    @Test
    fun whitespaceIsIgnored() {
        assertEquals("4", calculate(" 2 + 2 "))
        assertEquals("8", calculate("( 2 +2 ) * 2"))
    }
}
