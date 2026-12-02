package org.learningfromexperience.agentdebugrecorder.java;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Set;

/**
 * Plain values of well-known JDK types, rebuilt from the fields the JVM holds, so a pause shows {@code 0.05} instead
 * of {@code BigDecimal[intVal=null, scale=2, ...]}. Only the fields are read; no method of the program's objects runs.
 * Plain Java (the JDI part is in {@link JvmPauseWatcher}), so it is tested without a debug session.
 *
 * @author Ayan Dutta
 */
final class KnownValues {

    /** Boxed primitives: their {@code value} field is the value. */
    static final Set<String> BOXED = Set.of("java.lang.Integer", "java.lang.Long", "java.lang.Short", "java.lang.Byte",
            "java.lang.Double", "java.lang.Float", "java.lang.Character", "java.lang.Boolean");

    /** {@code BigDecimal.intCompact} when the value does not fit in a long and is held in {@code intVal}. */
    static final long INFLATED = Long.MIN_VALUE;

    private KnownValues() {
    }

    /** A {@code BigDecimal} from its fields {@code intCompact}, {@code scale} and {@code intVal}; null if they don't fit. */
    static @Nullable String bigDecimal(long intCompact, int scale, @Nullable BigInteger intVal) {
        if (intCompact != INFLATED) return BigDecimal.valueOf(intCompact, scale).toPlainString();
        return intVal == null ? null : new BigDecimal(intVal, scale).toPlainString();
    }

    /** A {@code BigInteger} from its fields {@code signum} and {@code mag} (big-endian ints, no sign). */
    static @NotNull BigInteger bigInteger(int signum, int @NotNull [] mag) {
        if (signum == 0 || mag.length == 0) return BigInteger.ZERO;
        byte[] bytes = new byte[mag.length * 4];
        for (int i = 0; i < mag.length; i++) {
            bytes[i * 4] = (byte) (mag[i] >>> 24);
            bytes[i * 4 + 1] = (byte) (mag[i] >>> 16);
            bytes[i * 4 + 2] = (byte) (mag[i] >>> 8);
            bytes[i * 4 + 3] = (byte) mag[i];
        }
        return new BigInteger(signum < 0 ? -1 : 1, bytes);
    }

    /** An {@code Instant} from {@code seconds} and {@code nanos}: {@code 2026-12-01T08:11:35Z}. */
    static @NotNull String instant(long seconds, int nanos) {
        return java.time.Instant.ofEpochSecond(seconds, nanos).toString();
    }

    /** A {@code Duration} from {@code seconds} and {@code nanos}: {@code PT1M30S}. */
    static @NotNull String duration(long seconds, int nanos) {
        return java.time.Duration.ofSeconds(seconds, nanos).toString();
    }

    /** A {@code LocalDate} from {@code year}, {@code month} and {@code day}: {@code 2026-12-01}. */
    static @NotNull String localDate(int year, int month, int day) {
        return java.time.LocalDate.of(year, month, day).toString();
    }

    /** A {@code LocalTime} from {@code hour}, {@code minute}, {@code second} and {@code nano}: {@code 13:41:35}. */
    static @NotNull String localTime(int hour, int minute, int second, int nano) {
        return java.time.LocalTime.of(hour, minute, second, nano).toString();
    }

    /** A {@code UUID} from {@code mostSigBits} and {@code leastSigBits}. */
    static @NotNull String uuid(long most, long least) {
        return new java.util.UUID(most, least).toString();
    }
}
