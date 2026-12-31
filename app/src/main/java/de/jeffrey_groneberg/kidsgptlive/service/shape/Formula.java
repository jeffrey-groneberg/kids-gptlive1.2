package de.jeffrey_groneberg.kidsgptlive.service.shape;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleBinaryOperator;
import java.util.function.DoubleUnaryOperator;

/**
 * A small calculator for formulas such as {@code 1 - x^2 - y^2}. The formulas come from a language model, so this
 * class only knows numbers, the listed variables and the listed functions. Nothing else can be expressed.
 *
 * <p>It reads the text once, from left to right, and builds a tree. {@code comparison} asks {@code sum} for its parts, {@code sum} asks {@code product} for its parts,
 * {@code product} asks {@code power}, and so on. That gives the usual precedence.
 *
 * <p>While reading, it also writes down the single {@link #steps} in the order in which they are calculated. With them
 * the display can calculate the same formula many times per second without understanding the text.
 */
public final class Formula {
    private static final int LONGEST = 400;
    private static final int DEEPEST = 40;

    private static final Map<String, DoubleUnaryOperator> FUNCTIONS = Map.ofEntries(
            Map.entry("sin", Math::sin), Map.entry("cos", Math::cos), Map.entry("tan", Math::tan),
            Map.entry("abs", Math::abs), Map.entry("sqrt", Math::sqrt), Map.entry("exp", Math::exp),
            Map.entry("ln", Math::log), Map.entry("floor", Math::floor), Map.entry("sign", Math::signum));
    private static final Map<String, DoubleBinaryOperator> FUNCTIONS_OF_TWO = Map.of(
            "min", Math::min, "max", Math::max, "mod", (a, b) -> a - b * Math.floor(a / b), "pow", Math::pow);
    private static final Map<String, Double> CONSTANTS = Map.of("pi", Math.PI, "e", Math.E);

    /** A part of the formula that can be calculated once the variables are known. */
    private interface Part {
        double value(double[] variables);
    }

    private final String text;
    private final List<String> variables;
    private final List<Object> steps = new ArrayList<>();
    private final Part root;
    private int position;
    private int depth;

    private Formula(String text, List<String> variables) {
        this.text = text.toLowerCase().replace(" ", "");
        this.variables = variables;
        this.root = comparison();
        if (position < this.text.length()) {
            throw mistake("Unexpected sign");
        }
    }

    /**
     * Reads a formula.
     *
     * @param variables the names that may appear, in the order in which {@link #value} receives them
     * @throws IllegalArgumentException when the text is not a formula
     */
    public static Formula parse(String text, String... variables) {
        if (text.length() > LONGEST) {
            throw new IllegalArgumentException("The formula is too long");
        }
        if (text.matches(".*[\\w.]\\s+[\\w.].*")) {
            throw new IllegalArgumentException("A sign is missing between two parts of " + text);
        }
        return new Formula(text, List.of(variables));
    }

    public double value(double... values) {
        return root.value(values);
    }

    /**
     * The formula as single steps for a stack: a number or a variable is put on the stack, an operation takes its
     * numbers from it and puts the result back. {@code 2*sin(t)} is {@code 2, "t", "sin", "*"}.
     */
    public List<Object> steps() {
        return List.copyOf(steps);
    }

    /** {@code x>0} is 1 where it is true and 0 everywhere else. Models like to cut shapes in this way. */
    private Part comparison() {
        Part left = sum();
        boolean less = next('<');
        if (!less && !next('>')) {
            if (!text.startsWith("==", position)) {
                return left;
            }
            position += 2;
            Part right = sum();
            steps.add("==");
            return v -> Math.abs(left.value(v) - right.value(v)) < 1e-6 ? 1 : 0;
        }
        next('=');
        Part right = sum();
        steps.add(less ? "<" : ">");
        return v -> less == left.value(v) < right.value(v) && left.value(v) != right.value(v) ? 1 : 0;
    }

    private Part sum() {
        if (++depth > DEEPEST) {
            throw mistake("Too many brackets");
        }
        Part left = product();
        while (true) {
            Part first = left;
            if (next('+')) {
                Part second = product();
                steps.add("+");
                left = v -> first.value(v) + second.value(v);
            } else if (next('-')) {
                Part second = product();
                steps.add("-");
                left = v -> first.value(v) - second.value(v);
            } else {
                depth--;
                return left;
            }
        }
    }

    private Part product() {
        Part left = signed();
        while (true) {
            Part first = left;
            if (next('*')) {
                Part second = signed();
                steps.add("*");
                left = v -> first.value(v) * second.value(v);
            } else if (next('/')) {
                Part second = signed();
                steps.add("/");
                left = v -> first.value(v) / second.value(v);
            } else if (next('%')) {
                Part second = signed();
                steps.add("mod");
                left = v -> FUNCTIONS_OF_TWO.get("mod").applyAsDouble(first.value(v), second.value(v));
            } else {
                return left;
            }
        }
    }

    private Part signed() {
        boolean negative = false;
        while (position < text.length() && (text.charAt(position) == '-' || text.charAt(position) == '+')) {
            negative ^= text.charAt(position++) == '-';
        }
        Part part = power();
        if (!negative) {
            return part;
        }
        steps.add("neg");
        return v -> -part.value(v);
    }

    private Part power() {
        Part base = atom();
        if (next('^')) {
            Part exponent = signed();
            steps.add("pow");
            return v -> Math.pow(base.value(v), exponent.value(v));
        }
        return base;
    }

    private Part atom() {
        if (next('(')) {
            Part inner = comparison();
            expect(')');
            return inner;
        }
        int start = position;
        while (position < text.length() && (Character.isDigit(text.charAt(position)) || text.charAt(position) == '.')) {
            position++;
        }
        if (position > start) {
            double number = Double.parseDouble(text.substring(start, position));
            steps.add(number);
            return v -> number;
        }
        while (position < text.length() && Character.isLetter(text.charAt(position))) {
            position++;
        }
        return named(text.substring(start, position));
    }

    private Part named(String name) {
        int variable = variables.indexOf(name);
        if (variable >= 0) {
            steps.add(name);
            return v -> v[variable];
        }
        if (CONSTANTS.containsKey(name)) {
            double constant = CONSTANTS.get(name);
            steps.add(constant);
            return v -> constant;
        }
        if (FUNCTIONS.containsKey(name)) {
            DoubleUnaryOperator function = FUNCTIONS.get(name);
            expect('(');
            Part inner = comparison();
            expect(')');
            steps.add(name);
            return v -> function.applyAsDouble(inner.value(v));
        }
        if (FUNCTIONS_OF_TWO.containsKey(name)) {
            DoubleBinaryOperator function = FUNCTIONS_OF_TWO.get(name);
            expect('(');
            Part result = comparison();
            do {
                expect(',');
                Part first = result;
                Part second = comparison();
                steps.add(name);
                result = v -> function.applyAsDouble(first.value(v), second.value(v));
            } while (position < text.length() && text.charAt(position) == ',');
            expect(')');
            return result;
        }
        if (name.equals("go")) {
            return go();
        }
        throw mistake(name.isEmpty() ? "Something is missing" : "Unknown name " + name);
    }

    /** {@code go(a, b, start, end)} moves softly from a to b while the time t goes from start to end. */
    private Part go() {
        int time = variables.indexOf("t");
        if (time < 0) {
            throw mistake("A form cannot change by itself. Write the thing again with another form, and it flows into it. There is no time here");
        }
        Part[] parts = new Part[4];
        for (int i = 0; i < parts.length; i++) {
            expect(i == 0 ? '(' : ',');
            parts[i] = comparison();
        }
        expect(')');
        steps.add("t");
        steps.add("go");
        return v -> go(parts[0].value(v), parts[1].value(v), parts[2].value(v), parts[3].value(v), v[time]);
    }

    static double go(double from, double to, double start, double end, double time) {
        double part = Math.clamp((time - start) / Math.max(1e-6, end - start), 0, 1);
        return from + (to - from) * part * part * (3 - 2 * part);
    }

    private boolean next(char sign) {
        if (position < text.length() && text.charAt(position) == sign) {
            position++;
            return true;
        }
        return false;
    }

    private void expect(char sign) {
        if (!next(sign)) {
            throw mistake("Expected " + sign);
        }
    }

    private IllegalArgumentException mistake(String message) {
        return new IllegalArgumentException(message + " at position " + position + " in " + text);
    }
}
