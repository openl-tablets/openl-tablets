package org.openl.rules.operator;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.MathContext;
import java.util.Calendar;
import java.util.Date;
import java.util.TimeZone;

import org.jspecify.annotations.Nullable;

import org.openl.rules.annotations.IgnoreVarargsMatching;
import org.openl.rules.annotations.Operator;
import org.openl.rules.annotations.Pure;
import org.openl.rules.util.DecimalArithmetic;
import org.openl.rules.util.Maths;
import org.openl.rules.util.Remainder;
import org.openl.rules.util.dates.DateInterval;

/**
 * @author snshor
 */
@IgnoreVarargsMatching
@Operator
@Pure
public final class Operators {

    private Operators() {
        // Utility class
    }

    // Add

    public static String add(Object x, String y) {
        return x + y;
    }

    public static String add(String x, Object y) {
        return x + y;
    }

    public static String add(String x, String y) {
        return x + y;
    }

    public static String add(boolean x, String y) {
        return x + y;
    }

    public static String add(String x, boolean y) {
        return x + y;
    }

    public static String add(char x, String y) {
        return x + y;
    }

    public static String add(String y, char x) {
        return y + x;
    }

    public static Date add(Date d, int days) {
        if (d == null) {
            return null;
        }
        var plain = plainDaysLater(d.getTime(), days);
        return plain != null ? new Date(plain) : calendarDaysLater(d, days);
    }

    /** The same time of the day some days later, as the calendar of the server counts it. */
    static Date calendarDaysLater(Date d, int days) {
        // We should use calendar to take into account daylight saving
        Calendar c = Calendar.getInstance();
        c.setTime(d);
        c.add(Calendar.DAY_OF_MONTH, days);
        return c.getTime();
    }

    private static final long MILLIS_IN_DAY = 24 * 60 * 60 * 1000L;
    /** The start of 1583, the first year wholly of the calendar of today, in any time zone. */
    private static final long PLAIN_DATES_FROM = -12_212_467_200_000L;
    /** The start of the year 9999, in any time zone. */
    private static final long PLAIN_DATES_TO = 253_370_678_400_000L;

    /**
     * The same time of the day some days later in the time zone of the server, counted without a calendar.
     *
     * <p>It is {@code null} when a calendar has to count it: for a date before 1583 or past the year 9998, and when
     * the clocks change within a day of the result, where the time of the day may not exist or may come twice.
     */
    static @Nullable Long plainDaysLater(long time, int days) {
        if (time < PLAIN_DATES_FROM || time >= PLAIN_DATES_TO) {
            return null;
        }
        var zone = TimeZone.getDefault();
        var sameOffset = time + days * MILLIS_IN_DAY;
        if (sameOffset < PLAIN_DATES_FROM || sameOffset >= PLAIN_DATES_TO) {
            return null;
        }
        var offset = zone.getOffset(sameOffset);
        var later = sameOffset + zone.getOffset(time) - offset;
        for (var around = -1; around <= 1; around++) {
            if (zone.getOffset(later + around * MILLIS_IN_DAY) != offset) {
                return null;
            }
        }
        return later;
    }

    public static byte add(byte x, byte y) {
        return (byte) (x + y);
    }

    public static short add(short x, short y) {
        return (short) (x + y);
    }

    public static int add(int x, int y) {
        return x + y;
    }

    public static long add(long x, long y) {
        return x + y;
    }

    public static float add(float x, float y) {
        return x + y;
    }

    public static double add(double x, double y) {
        return DecimalArithmetic.add(x, y);
    }

    public static Byte add(Byte x, Byte y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return (byte) (x + y);
    }

    public static Short add(Short x, Short y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return (short) (x + y);
    }

    public static Integer add(Integer x, Integer y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return x + y;
    }

    public static Long add(Long x, Long y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return x + y;
    }

    public static Float add(Float x, Float y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return x + y;
    }

    public static Double add(Double x, Double y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return DecimalArithmetic.add(x, y);
    }

    public static BigInteger add(BigInteger x, BigInteger y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return x.add(y);
    }

    public static BigDecimal add(BigDecimal x, BigDecimal y) {
        if (x == null) {
            return y;
        } else if (y == null) {
            return x;
        }
        return x.add(y);
    }

    // Subtract
    public static byte subtract(byte x, byte y) {
        return (byte) (x - y);
    }

    public static short subtract(short x, short y) {
        return (short) (x - y);
    }

    public static int subtract(int x, int y) {
        return x - y;
    }

    public static long subtract(long x, long y) {
        return x - y;
    }

    public static float subtract(float x, float y) {
        return x - y;
    }

    public static double subtract(double x, double y) {
        return DecimalArithmetic.subtract(x, y);
    }

    public static Byte subtract(Byte x, Byte y) {
        if (x == null && y != null) {
            return (byte) -y;
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return (byte) (x - y);
    }

    public static Short subtract(Short x, Short y) {
        if (x == null && y != null) {
            return (short) -y;
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return (short) (x - y);
    }

    public static Integer subtract(Integer x, Integer y) {
        if (x == null && y != null) {
            return -y;
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return x - y;
    }

    public static Long subtract(Long x, Long y) {
        if (x == null && y != null) {
            return -y;
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return x - y;
    }

    public static Float subtract(Float x, Float y) {
        if (x == null && y != null) {
            return -y;
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return x - y;
    }

    public static Double subtract(Double x, Double y) {
        if (x == null && y != null) {
            return -y;
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return DecimalArithmetic.subtract(x, y);
    }

    public static BigInteger subtract(BigInteger x, BigInteger y) {
        if (x == null && y != null) {
            return y.negate();
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return x.subtract(y);
    }

    public static BigDecimal subtract(BigDecimal x, BigDecimal y) {
        if (x == null && y != null) {
            return y.negate();
        } else if (x == null) {
            return null;
        } else if (y == null) {
            return x;
        }
        return x.subtract(y);
    }

    // Multiply
    public static byte multiply(byte x, byte y) {
        return (byte) (x * y);
    }

    public static short multiply(short x, short y) {
        return (short) (x * y);
    }

    public static int multiply(int x, int y) {
        return x * y;
    }

    public static long multiply(long x, long y) {
        return x * y;
    }

    public static float multiply(float x, float y) {
        return x * y;
    }

    public static double multiply(double x, double y) {
        return DecimalArithmetic.multiply(x, y);
    }

    public static Byte multiply(Byte x, Byte y) {
        if (x == null || y == null) {
            return null;
        }
        return (byte) (x * y);
    }

    public static Short multiply(Short x, Short y) {
        if (x == null || y == null) {
            return null;
        }
        return (short) (x * y);
    }

    public static Integer multiply(Integer x, Integer y) {
        if (x == null || y == null) {
            return null;
        }
        return x * y;
    }

    public static Long multiply(Long x, Long y) {
        if (x == null || y == null) {
            return null;
        }
        return x * y;
    }

    public static Float multiply(Float x, Float y) {
        if (x == null || y == null) {
            return null;
        }
        return x * y;
    }

    public static Double multiply(Double x, Double y) {
        if (x == null || y == null) {
            return null;
        }
        return DecimalArithmetic.multiply(x, y);
    }

    public static BigInteger multiply(BigInteger x, BigInteger y) {
        if (x == null || y == null) {
            return null;
        }
        return x.multiply(y);
    }

    public static BigDecimal multiply(BigDecimal x, BigDecimal y) {
        if (x == null || y == null) {
            return null;
        }
        return x.multiply(y);
    }

    // Divide
    public static double divide(byte x, byte y) {
        return (double) x / y;
    }

    public static double divide(short x, short y) {
        return (double) x / y;
    }

    public static double divide(int x, int y) {
        return (double) x / y;
    }

    public static double divide(long x, long y) {
        return (double) x / y;
    }

    public static float divide(float x, float y) {
        return x / y;
    }

    public static double divide(double x, double y) {
        return DecimalArithmetic.divide(x, y);
    }

    public static Double divide(Byte x, Byte y) {
        if (x == null || y == null) {
            return null;
        }
        return (double) x / y;
    }

    public static Double divide(Short x, Short y) {
        if (x == null || y == null) {
            return null;
        }
        return (double) x / y;
    }

    public static Double divide(Integer x, Integer y) {
        if (x == null || y == null) {
            return null;
        }
        return (double) x / y;
    }

    public static Double divide(Long x, Long y) {
        if (x == null || y == null) {
            return null;
        }
        return (double) x / y;
    }

    public static Float divide(Float x, Float y) {
        if (x == null || y == null) {
            return null;
        }
        return x / y;
    }

    public static Double divide(Double x, Double y) {
        if (x == null || y == null) {
            return null;
        }
        return DecimalArithmetic.divide(x, y);
    }

    public static BigDecimal divide(BigInteger x, BigInteger y) {
        if (x == null || y == null) {
            return null;
        }
        return new BigDecimal(x).divide(new BigDecimal(y), MathContext.DECIMAL128);
    }

    public static BigDecimal divide(BigDecimal x, BigDecimal y) {
        if (x == null || y == null) {
            return null;
        }
        return x.divide(y, MathContext.DECIMAL128);
    }

    // Bitwise operators
    //
    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static float dec(float x) {
        return x - 1;
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static double dec(double x) {
        return subtract(x, 1d);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static byte dec(byte x) {
        return (byte) (x - 1);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static short dec(short x) {
        return (short) (x - 1);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static int dec(int x) {
        return x - 1;
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static long dec(long x) {
        return x - 1;
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Byte dec(Byte x) {
        return subtract(x, Byte.valueOf((byte) 1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Short dec(Short x) {
        return subtract(x, Short.valueOf((byte) 1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Integer dec(Integer x) {
        return subtract(x, Integer.valueOf(1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Long dec(Long x) {
        return subtract(x, Long.valueOf(1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Float dec(Float x) {
        return subtract(x, Float.valueOf(1f));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Double dec(Double x) {
        return subtract(x, Double.valueOf(1d));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static BigInteger dec(BigInteger x) {
        return subtract(x, BigInteger.ONE);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static BigDecimal dec(BigDecimal x) {
        return subtract(x, BigDecimal.ONE);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static byte inc(byte x) {
        return (byte) (x + 1);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static short inc(short x) {
        return (short) (x + 1);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static float inc(float x) {
        return x + 1;
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static double inc(double x) {
        return add(x, 1d);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static int inc(int x) {
        return x + 1;
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static long inc(long x) {
        return x + 1;
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Byte inc(Byte x) {
        return add(x, Byte.valueOf((byte) 1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Short inc(Short x) {
        return add(x, Short.valueOf((byte) 1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Integer inc(Integer x) {
        return add(x, Integer.valueOf(1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Long inc(Long x) {
        return add(x, Long.valueOf(1));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Float inc(Float x) {
        return add(x, Float.valueOf(1f));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.26.1")
    public static Double inc(Double x) {
        return add(x, Double.valueOf(1d));
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static BigInteger inc(BigInteger x) {
        return add(x, BigInteger.ONE);
    }

    /**
     * @deprecated It will be removed without replacement.
     */
    // The ++ and -- operators of rules dispatch here; removing this overload breaks the rules that use them.
    @SuppressWarnings("java:S1133")
    @Deprecated(since = "5.22.7")
    public static BigDecimal inc(BigDecimal x) {
        return add(x, BigDecimal.ONE);
    }

    // Power

    /**
     * Raises {@code x} to the power of {@code y}: {@code x ** y} gives the same result as {@code pow(x, y)}.
     */
    public static @Nullable Double pow(@Nullable Double x, @Nullable Double y) {
        return Maths.pow(x, y);
    }

    /**
     * Raises {@code x} to the power of {@code n}: {@code x ** n} gives the same result as {@code pow(x, n)}.
     */
    public static @Nullable Double pow(@Nullable Double x, @Nullable Integer n) {
        return Maths.pow(x, n);
    }

    /**
     * Raises {@code x} to the power of {@code n}: {@code x ** n} gives the same result as {@code pow(x, n)}.
     */
    public static @Nullable Double pow(@Nullable Long x, @Nullable Integer n) {
        return Maths.pow(x, n);
    }

    /**
     * Raises {@code x} to the whole power {@code n}: {@code x ** n} gives the same result as {@code pow(x, n)}.
     */
    public static @Nullable BigInteger pow(@Nullable BigInteger x, @Nullable Integer n) {
        return Maths.pow(x, n);
    }

    /**
     * Raises {@code x} to the whole power {@code n}: {@code x ** n} gives the same result as {@code pow(x, n)}.
     */
    public static @Nullable BigDecimal pow(@Nullable BigDecimal x, @Nullable Integer n) {
        return Maths.pow(x, n);
    }

    // Negative

    public static byte negative(byte x) {
        return (byte) -x;
    }

    public static short negative(short x) {
        return (short) -x;
    }

    public static float negative(float x) {
        return -x;
    }

    public static double negative(double x) {
        return -x;
    }

    public static int negative(int x) {
        return -x;
    }

    public static long negative(long x) {
        return -x;
    }

    public static Byte negative(Byte x) {
        return x == null ? null : (byte) -x;
    }

    public static Short negative(Short x) {
        return x == null ? null : (short) -x;
    }

    public static Float negative(Float x) {
        return x == null ? null : -x;
    }

    public static Double negative(Double x) {
        return x == null ? null : -x;
    }

    public static Integer negative(Integer x) {
        return x == null ? null : -x;
    }

    public static Long negative(Long x) {
        return x == null ? null : -x;
    }

    public static BigInteger negative(BigInteger x) {
        return x != null ? x.negate() : null;
    }

    public static BigDecimal negative(BigDecimal x) {
        return x != null ? x.negate() : null;
    }

    public static float positive(float x) {
        return x;
    }

    public static double positive(double x) {
        return x;
    }

    public static byte positive(byte x) {
        return x;
    }

    public static short positive(short x) {
        return x;
    }

    public static int positive(int x) {
        return x;
    }

    public static long positive(long x) {
        return x;
    }

    public static Float positive(Float x) {
        return x;
    }

    public static Double positive(Double x) {
        return x;
    }

    public static Byte positive(Byte x) {
        return x;
    }

    public static Short positive(Short x) {
        return x;
    }

    public static Integer positive(Integer x) {
        return x;
    }

    public static Long positive(Long x) {
        return x;
    }

    public static BigInteger positive(BigInteger x) {
        return x;
    }

    public static BigDecimal positive(BigDecimal x) {
        return x;
    }

    public static Boolean not(Boolean x) {
        return x == null ? null : !x;
    }

    public static Boolean or(Boolean x, Boolean y) {
        if (Boolean.TRUE.equals(x) || Boolean.TRUE.equals(y)) {
            return Boolean.TRUE;
        }
        return x == null || y == null ? null : Boolean.FALSE;
    }

    public static Boolean and(Boolean x, Boolean y) {
        if (Boolean.FALSE.equals(x) || Boolean.FALSE.equals(y)) {
            return Boolean.FALSE;
        }
        return x == null || y == null ? null : Boolean.TRUE;
    }

    // Remainder: x % y gives the same result as remainder(x, y).

    public static @Nullable Byte rem(@Nullable Byte x, @Nullable Byte y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable Short rem(@Nullable Short x, @Nullable Short y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable Integer rem(@Nullable Integer x, @Nullable Integer y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable Long rem(@Nullable Long x, @Nullable Long y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable Float rem(@Nullable Float x, @Nullable Float y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable Double rem(@Nullable Double x, @Nullable Double y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable BigInteger rem(@Nullable BigInteger x, @Nullable BigInteger y) {
        return Remainder.remainder(x, y);
    }

    public static @Nullable BigDecimal rem(@Nullable BigDecimal x, @Nullable BigDecimal y) {
        return Remainder.remainder(x, y);
    }

    public static Integer subtract(Date d1, Date d2) {
        var diff = DateInterval.between(d2, d1).toDays();
        return diff == null ? null : diff.intValue();
    }

    public static Date subtract(Date d, int days) {
        return add(d, -days);
    }

}
