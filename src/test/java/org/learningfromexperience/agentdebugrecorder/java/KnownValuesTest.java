package org.learningfromexperience.agentdebugrecorder.java;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Tests for {@link KnownValues}: values rebuilt from the fields the JVM holds.
 *
 * @author Ayan Dutta
 */
class KnownValuesTest {

    @Test
    @DisplayName("J-01: BigDecimal from intCompact and scale, as in the pause of 1 Dec (rate 0.05, total 175.00)")
    void bigDecimalCompact() {
        assertEquals("0.05", KnownValues.bigDecimal(5, 2, null));
        assertEquals("175.00", KnownValues.bigDecimal(17500, 2, null));
        assertEquals("-3", KnownValues.bigDecimal(-3, 0, null));
        assertEquals("1200", KnownValues.bigDecimal(12, -2, null));
    }

    @Test
    @DisplayName("J-02: BigDecimal and BigInteger too large for a long, from signum and mag")
    void bigValues() {
        BigInteger big = new BigInteger("-123456789012345678901234567890");
        int[] mag = magOf(big.abs());
        assertEquals(big, KnownValues.bigInteger(-1, mag));
        assertEquals(BigInteger.ZERO, KnownValues.bigInteger(0, new int[0]));
        assertEquals(new BigDecimal(big, 4).toPlainString(), KnownValues.bigDecimal(KnownValues.INFLATED, 4, big));
        assertNull(KnownValues.bigDecimal(KnownValues.INFLATED, 4, null));
    }

    @Test
    @DisplayName("J-03: Instant, Duration, LocalDate, LocalTime and UUID from their fields")
    void timeAndIds() {
        assertEquals("2026-12-01T08:11:35Z", KnownValues.instant(1_796_112_695L, 0));
        assertEquals("2026-12-01T08:11:35.250Z", KnownValues.instant(1_796_112_695L, 250_000_000));
        assertEquals("PT1M30S", KnownValues.duration(90, 0));
        assertEquals("2026-12-01", KnownValues.localDate(2026, 12, 1));
        assertEquals("13:41:35", KnownValues.localTime(13, 41, 35, 0));
        assertEquals("00000000-0000-0001-0000-000000000002", KnownValues.uuid(1, 2));
    }

    /** The {@code mag} array the JVM holds for a positive value: big-endian 32-bit words, no leading zero word. */
    private static int[] magOf(BigInteger positive) {
        byte[] b = positive.toByteArray();
        int start = b[0] == 0 ? 1 : 0;
        int len = b.length - start;
        int[] mag = new int[(len + 3) / 4];
        for (int i = 0; i < len; i++) {
            int fromEnd = len - 1 - i;
            mag[mag.length - 1 - fromEnd / 4] |= (b[start + i] & 0xff) << ((fromEnd % 4) * 8);
        }
        return mag;
    }
}
