package com.kingai.chart.engine

import org.junit.Assert.*
import org.junit.Test

class PriceAxisOcrEngineTest {

    @Test
    fun parsesCommonTradingViewPriceFormats() {
        assertEquals(95234.5, PriceAxisOcrEngine.parsePrice("95,234.5")!!, 0.001)
        assertEquals(1.08450, PriceAxisOcrEngine.parsePrice("1.08450")!!, 0.000001)
        assertEquals(1234.56, PriceAxisOcrEngine.parsePrice("1.234,56")!!, 0.001)
        assertEquals(95300.0, PriceAxisOcrEngine.parsePrice("95.3K")!!, 0.001)
        assertEquals(-12.5, PriceAxisOcrEngine.parsePrice("-12.5")!!, 0.001)
    }

    @Test
    fun parsesGroupedLargeNumbersAndSuffixes() {
        assertEquals(1234567.0, PriceAxisOcrEngine.parsePrice("1,234,567")!!, 0.001)
        assertEquals(1234567.0, PriceAxisOcrEngine.parsePrice("1.234.567")!!, 0.001)
        assertEquals(2500000.0, PriceAxisOcrEngine.parsePrice("2.5M")!!, 0.001)
    }

    @Test
    fun normalizesPersianArabicDigitsAndUnicodeMinus() {
        assertEquals(95234.5, PriceAxisOcrEngine.parsePrice("۹۵٬۲۳۴٫۵")!!, 0.001)
        assertEquals(95234.5, PriceAxisOcrEngine.parsePrice("٩٥٬٢٣٤٫٥")!!, 0.001)
        assertEquals(-12.5, PriceAxisOcrEngine.parsePrice("−12.5")!!, 0.001)
    }

    @Test
    fun ignoresTextWithoutNumericPrice() {
        assertNull(PriceAxisOcrEngine.parsePrice("BTCUSD"))
        assertNull(PriceAxisOcrEngine.parsePrice("Price"))
        assertNull(PriceAxisOcrEngine.parsePrice(""))
    }
}
