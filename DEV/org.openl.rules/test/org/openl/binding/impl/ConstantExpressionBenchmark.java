package org.openl.binding.impl;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.MessageFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Fork;
import org.openjdk.jmh.annotations.Measurement;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Warmup;

import org.openl.OpenL;
import org.openl.engine.OpenLManager;
import org.openl.rules.util.LikePattern;
import org.openl.source.impl.StringSourceCodeModule;
import org.openl.types.IOpenMethod;
import org.openl.vm.IRuntimeEnv;

/**
 * Measures what the literals of a rule expression cost on every call.
 *
 * <p>Each case is a pair. The first benchmark runs an expression as a rule author writes it: arithmetic on literals,
 * or a function that takes its pattern or format as text. The second one, named {@code ...Precalculated} or
 * {@code ...Precompiled}, runs the same work with the constant part prepared once. The gap between the two is the
 * most that precalculation at compile time can save.
 *
 * <p>A benchmark named {@code ...ByVariable} takes the pattern from a variable, as a rule does with a pattern that
 * comes from a table cell or a request: its text is known only when the call runs.
 *
 * <p>Run it from the root of the repository:
 *
 * <pre>
 * ./mvnw test-compile exec:exec -pl DEV/org.openl.rules -Dexec.executable=java -Dexec.classpathScope=test \
 *     -Dexec.args="-cp %classpath org.openjdk.jmh.Main ConstantExpressionBenchmark"
 * </pre>
 *
 * <p>Add {@code -prof gc} to the arguments to see the memory allocated per call.
 *
 * @author Yury Molchan
 */
@Fork(1)
@Warmup(iterations = 3, time = 1)
@Measurement(iterations = 5, time = 1)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
public class ConstantExpressionBenchmark {

    private static final String HEADER = "Object main(double x, String text, String day, Date date, int days, BigDecimal premium)";
    private static final String LIKE_PATTERN = "@@-####-*";
    private static final String DATE_PATTERN = "yyyy-MM-dd";
    private static final String NUMBER_PATTERN = "#,##0.00";
    private static final String MESSAGE_PATTERN = "Policy {0} costs {1}";

    private final Object[] arguments = {1234.5, "AB-1234-xyz", "2026-12-12",
            new GregorianCalendar(2026, 11, 12).getTime(), 30, new BigDecimal("1234.50")};
    private final double x = (Double) arguments[0];
    private final String text = (String) arguments[1];
    private final String day = (String) arguments[2];
    private final Date date = (Date) arguments[3];

    private IRuntimeEnv env;

    private IOpenMethod arithmetic;
    private IOpenMethod arithmeticPrecalculated;
    private IOpenMethod chain;
    private IOpenMethod chainPrecalculated;
    private IOpenMethod percent;
    private IOpenMethod percentPrecalculated;
    private IOpenMethod concatenation;
    private IOpenMethod concatenationPrecalculated;
    private IOpenMethod like;
    private IOpenMethod formatDate;
    private IOpenMethod toDate;
    private IOpenMethod formatNumber;
    private IOpenMethod formatMessage;
    private IOpenMethod likeByVariable;
    private IOpenMethod formatDateByVariable;
    private IOpenMethod toDateByVariable;
    private IOpenMethod formatNumberByVariable;
    private IOpenMethod formatMessageByVariable;

    private Pattern likePattern;
    private SimpleDateFormat dateFormat;
    private DecimalFormat numberFormat;
    private MessageFormat messageFormat;

    @Setup
    public void setup() {
        var openl = OpenL.getInstance();
        env = openl.getVm().getRuntimeEnv();

        arithmetic = compile(openl, "1000 * 0.12 + 25 * x");
        arithmeticPrecalculated = compile(openl, "120.0 + 25 * x");
        chain = compile(openl, "days * 24 * 60");
        chainPrecalculated = compile(openl, "days * 1440");
        percent = compile(openl, "premium * (1 + 5%)");
        percentPrecalculated = compile(openl, "premium * 1.05");
        concatenation = compile(openl, "\"Policy\" + \" \" + \"number\" + \": \" + text");
        concatenationPrecalculated = compile(openl, "\"Policy number: \" + text");
        like = compile(openl, "like(text, \"%s\")".formatted(LIKE_PATTERN));
        formatDate = compile(openl, "format(date, \"%s\")".formatted(DATE_PATTERN));
        toDate = compile(openl, "toDate(day, \"%s\")".formatted(DATE_PATTERN));
        formatNumber = compile(openl, "toString(x, \"%s\")".formatted(NUMBER_PATTERN));
        formatMessage = compile(openl, "format(\"%s\", text, x)".formatted(MESSAGE_PATTERN));

        likeByVariable = compile(openl, "String pattern = \"%s\"; like(text, pattern)".formatted(LIKE_PATTERN));
        formatDateByVariable = compile(openl, "String pattern = \"%s\"; format(date, pattern)".formatted(DATE_PATTERN));
        toDateByVariable = compile(openl, "String pattern = \"%s\"; toDate(day, pattern)".formatted(DATE_PATTERN));
        formatNumberByVariable = compile(openl, "String pattern = \"%s\"; toString(x, pattern)".formatted(NUMBER_PATTERN));
        formatMessageByVariable = compile(openl, "String pattern = \"%s\"; format(pattern, text, x)".formatted(MESSAGE_PATTERN));

        likePattern = LikePattern.compile(LIKE_PATTERN);
        dateFormat = new SimpleDateFormat(DATE_PATTERN, Locale.US);
        dateFormat.setLenient(false);
        numberFormat = new DecimalFormat(NUMBER_PATTERN, DecimalFormatSymbols.getInstance(Locale.US));
        messageFormat = new MessageFormat(MESSAGE_PATTERN, Locale.US);
    }

    private static IOpenMethod compile(OpenL openl, String expression) {
        var bindingContext = openl.getBinder().makeBindingContext();
        var header = OpenLManager.makeMethodHeader(openl, new StringSourceCodeModule(HEADER, null), bindingContext);
        var method = OpenLManager
                .makeMethod(openl, new StringSourceCodeModule(expression, null), header, bindingContext);
        if (!bindingContext.getMessages().isEmpty()) {
            throw new IllegalStateException("'%s' is not compiled: %s"
                    .formatted(expression, bindingContext.getMessages()));
        }
        return method;
    }

    private Object run(IOpenMethod method) {
        return method.invoke(null, arguments, env);
    }

    @Benchmark
    public Object arithmetic() {
        return run(arithmetic);
    }

    @Benchmark
    public Object arithmeticPrecalculated() {
        return run(arithmeticPrecalculated);
    }

    @Benchmark
    public Object chain() {
        return run(chain);
    }

    @Benchmark
    public Object chainPrecalculated() {
        return run(chainPrecalculated);
    }

    @Benchmark
    public Object percent() {
        return run(percent);
    }

    @Benchmark
    public Object percentPrecalculated() {
        return run(percentPrecalculated);
    }

    @Benchmark
    public Object concatenation() {
        return run(concatenation);
    }

    @Benchmark
    public Object concatenationPrecalculated() {
        return run(concatenationPrecalculated);
    }

    @Benchmark
    public Object like() {
        return run(like);
    }

    @Benchmark
    public Object likePrecompiled() {
        return likePattern.matcher(text).matches();
    }

    @Benchmark
    public Object formatDate() {
        return run(formatDate);
    }

    // The formats of java.text are not thread-safe, so a shared precompiled one is copied for every call.
    @Benchmark
    public Object formatDatePrecompiled() {
        return ((SimpleDateFormat) dateFormat.clone()).format(date);
    }

    @Benchmark
    public Object toDate() {
        return run(toDate);
    }

    @Benchmark
    public Object toDatePrecompiled() throws Exception {
        return ((SimpleDateFormat) dateFormat.clone()).parse(day);
    }

    @Benchmark
    public Object formatNumber() {
        return run(formatNumber);
    }

    @Benchmark
    public Object formatNumberPrecompiled() {
        return ((DecimalFormat) numberFormat.clone()).format(x);
    }

    @Benchmark
    public Object formatMessage() {
        return run(formatMessage);
    }

    @Benchmark
    public Object likeByVariable() {
        return run(likeByVariable);
    }

    @Benchmark
    public Object formatDateByVariable() {
        return run(formatDateByVariable);
    }

    @Benchmark
    public Object toDateByVariable() {
        return run(toDateByVariable);
    }

    @Benchmark
    public Object formatNumberByVariable() {
        return run(formatNumberByVariable);
    }

    @Benchmark
    public Object formatMessageByVariable() {
        return run(formatMessageByVariable);
    }

    @Benchmark
    public Object formatMessagePrecompiled() {
        return ((MessageFormat) messageFormat.clone()).format(new Object[]{text, x});
    }
}
