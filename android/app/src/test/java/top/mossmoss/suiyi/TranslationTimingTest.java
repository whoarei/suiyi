package top.mossmoss.suiyi;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class TranslationTimingTest {
    @Test
    public void tiersCountUnicodeCodePointsAndNormalizedLines() {
        assertEquals(30_000, TranslationTiming.of("😀".repeat(120)).timeoutMillis());
        assertEquals(60_000, TranslationTiming.of("字".repeat(121)).timeoutMillis());
        assertEquals(60_000, TranslationTiming.of("a".repeat(600)).timeoutMillis());
        assertEquals(90_000, TranslationTiming.of("a".repeat(601)).timeoutMillis());

        TranslationTiming fiveLines = TranslationTiming.of("a\r\nb\rc\n\nd");
        assertEquals(new TranslationTiming(8, 5), fiveLines);
        assertEquals(30_000, fiveLines.timeoutMillis());
        assertEquals(60_000, TranslationTiming.of("a\r\nb\rc\n\nd\n").timeoutMillis());
        assertEquals(90_000, TranslationTiming.of("a".repeat(600) + "\n\n\n\n\n").timeoutMillis());
    }
}
