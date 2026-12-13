package com.jseasycount.domain;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

/** 币种快照与折算：预设表、符号展示与四舍五入到分。 */
public class CurrenciesTest {

    @Before
    public void usePresets() {
        Currencies.setAll(null);
    }

    @Test
    public void presetsAreAvailableAsFallback() {
        assertEquals(7, Currencies.all().size());
        assertTrue(Currencies.has("CNY"));
        assertTrue(Currencies.has("USD"));
        assertFalse(Currencies.has("XXX"));
    }

    @Test
    public void presetOrderIsStable() {
        String[] codes = Currencies.presetCodes();
        assertEquals(7, codes.length);
        assertEquals("CNY", codes[0]);
        assertEquals("USD", codes[1]);
    }

    @Test
    public void symbolFallsBackToCodeForAmbiguousCurrencies() {
        assertEquals("¥", Currencies.symbol("CNY"));
        assertEquals("$", Currencies.symbol("USD"));
        // 日元与人民币同符号，需要带代码区分
        assertTrue(Currencies.symbol("JPY").contains("JPY"));
    }

    @Test
    public void unknownCurrencyKeepsMoneyVisible() {
        assertTrue(Currencies.symbol("XXX").startsWith("XXX"));
        assertEquals(1.0, Currencies.rateToCny("XXX"), 0.0001);
    }

    @Test
    public void convertUsesPresetRates() {
        assertEquals(71000L, Currencies.convert(10000L, "USD", "CNY"));
        assertEquals(10000L, Currencies.convert(71000L, "CNY", "USD"));
        assertEquals(0L, Currencies.convert(0L, "USD", "CNY"));
    }

    @Test
    public void convertRoundsHalfUpToCent() {
        // 1000 分日元 ≈ 41.5 分人民币
        assertEquals(42L, Currencies.convert(1000L, "JPY", "CNY"));
    }

    @Test
    public void convertSameCurrencyIsIdentity() {
        assertEquals(123456L, Currencies.convert(123456L, "EUR", "EUR"));
        assertEquals(999L, Currencies.convert(999L, null, null));
    }

    @Test
    public void convertRoundTripStaysWithinOneCent() {
        long source = 100000L;
        long cny = Currencies.convert(source, "GBP", "CNY");
        long back = Currencies.convert(cny, "CNY", "GBP");
        assertTrue(Math.abs(back - source) <= 1L);
    }

    @Test
    public void seedMatchesPresetTable() {
        assertEquals(7, Currencies.seed().size());
        assertEquals("CNY", Currencies.seed().get(0).code);
        assertTrue(Currencies.seed().get(0).preset);
    }
}
