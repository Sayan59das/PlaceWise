package com.placewise;

import java.math.BigDecimal;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * The values the web page sent, such as "rollNo=CU2520&cgpa=7.85". The web twin of ConsoleInput:
 * it turns text into numbers and gives a clear message when that fails.
 */
public class Form {

    private final Map<String, String> values = new HashMap<>();

    /** Parses name=value pairs joined by &amp;, decoding + and %20 and so on. */
    public static Form parse(String encoded) {
        Form form = new Form();
        if (encoded == null || encoded.isEmpty()) {
            return form;
        }
        for (String pair : encoded.split("&")) {
            int equals = pair.indexOf('=');
            String name = pair;
            String value = "";
            if (equals >= 0) {
                name = pair.substring(0, equals);
                value = pair.substring(equals + 1);
            }
            form.values.put(URLDecoder.decode(name, StandardCharsets.UTF_8),
                    URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return form;
    }

    /** The trimmed text, or "" when the value is missing. */
    public String text(String name) {
        String value = values.get(name);
        if (value == null) {
            return "";
        }
        return value.trim();
    }

    public int integer(String name) {
        String text = text(name);
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(problem(name, text, "a whole number"));
        }
    }

    /** A whole number, or the default when the value is missing. */
    public int integer(String name, int defaultValue) {
        if (text(name).isEmpty()) {
            return defaultValue;
        }
        return integer(name);
    }

    public long number(String name) {
        String text = text(name);
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(problem(name, text, "a whole number"));
        }
    }

    public long number(String name, long defaultValue) {
        if (text(name).isEmpty()) {
            return defaultValue;
        }
        return number(name);
    }

    /** Refuses absurd numbers such as 1e999999999 before they can ask for huge amounts of memory. */
    public BigDecimal decimal(String name) {
        String text = text(name);
        BigDecimal value;
        try {
            value = new BigDecimal(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(problem(name, text, "a number"));
        }
        if (value.precision() - value.scale() > 9 || value.scale() > 20) {
            throw new IllegalArgumentException("'" + text + "' is too large or too precise (" + name + ")");
        }
        return value;
    }

    /** A decimal, or the default (which may be null) when the value is missing. */
    public BigDecimal decimal(String name, BigDecimal defaultValue) {
        if (text(name).isEmpty()) {
            return defaultValue;
        }
        return decimal(name);
    }

    private static String problem(String name, String text, String expected) {
        if (text.isEmpty()) {
            return "Please fill in " + name;
        }
        return "'" + text + "' is not " + expected + " (" + name + ")";
    }
}
