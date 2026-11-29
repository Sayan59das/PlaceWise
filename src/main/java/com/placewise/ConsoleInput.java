package com.placewise;

import java.io.InputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Scanner;

/**
 * Reads answers from the user. Every read method asks again on bad input (blank, letters instead of
 * a number, out of range, absurd values like 1e999999999), so typing nonsense never crashes the program.
 * It takes an InputStream and a PrintStream instead of System.in and System.out, so tests can feed
 * scripted answers and read the output.
 */
public class ConsoleInput {

    /** Thrown when the input ends (for example the end of a script). It is not an error. */
    public static class InputEnded extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public InputEnded() {
            super("Input ended");
        }
    }

    private final Scanner scanner;
    private final PrintStream out;

    public ConsoleInput(InputStream input, PrintStream output) {
        this.scanner = new Scanner(input, StandardCharsets.UTF_8);
        this.out = output;
    }

    public PrintStream out() {
        return out;
    }

    public void println(String text) {
        out.println(text);
    }

    public void blank() {
        out.println();
    }

    /** One raw line. */
    public String line(String prompt) {
        out.print(prompt + ": ");
        out.flush();
        if (!scanner.hasNextLine()) {
            out.println();
            throw new InputEnded();
        }
        return scanner.nextLine();
    }

    /** Text that must not be blank. */
    public String text(String prompt) {
        while (true) {
            String answer = line(prompt).trim();
            if (!answer.isEmpty()) {
                return answer;
            }
            println("This cannot be blank. Try again.");
        }
    }

    /** Text where Enter keeps the default value. */
    public String text(String prompt, String defaultValue) {
        String shown = prompt;
        if (!defaultValue.isEmpty()) {
            shown = prompt + " [" + defaultValue + "]";
        }
        String answer = line(shown).trim();
        if (answer.isEmpty()) {
            return defaultValue;
        }
        return answer;
    }

    public int integer(String prompt, int min, int max) {
        return readInteger(prompt, min, max, null);
    }

    /** A whole number where Enter keeps the default value. */
    public int integer(String prompt, int min, int max, int defaultValue) {
        return readInteger(prompt, min, max, defaultValue);
    }

    private int readInteger(String prompt, int min, int max, Integer defaultValue) {
        String range = "at least " + min;
        if (max < 1_000_000) {
            range = min + "-" + max;
        }
        String suffix = " (" + range + ")";
        if (defaultValue != null) {
            suffix = " (" + range + ", Enter = " + defaultValue + ")";
        }
        while (true) {
            String answer = line(prompt + suffix).trim();
            if (answer.isEmpty() && defaultValue != null) {
                return defaultValue;
            }
            try {
                int value = Integer.parseInt(answer);
                if (value >= min && value <= max) {
                    return value;
                }
                println("Please enter a number in the range " + range + ".");
            } catch (NumberFormatException e) {
                if (answer.isEmpty()) {
                    println("Please type a number.");
                } else {
                    println("'" + answer + "' is not a whole number.");
                }
            }
        }
    }

    /** A long number (used for the random seed) where Enter keeps the default value. */
    public long number(String prompt, long defaultValue) {
        while (true) {
            String answer = line(prompt + " (Enter = " + defaultValue + ")").trim();
            if (answer.isEmpty()) {
                return defaultValue;
            }
            try {
                return Long.parseLong(answer);
            } catch (NumberFormatException e) {
                println("'" + answer + "' is not a whole number.");
            }
        }
    }

    public BigDecimal decimal(String prompt, BigDecimal min, BigDecimal max) {
        while (true) {
            BigDecimal value = parseDecimal(line(prompt + " (" + min + "-" + max + ")").trim(), min, max);
            if (value != null) {
                return value;
            }
        }
    }

    /** A decimal where Enter keeps the default value. */
    public BigDecimal decimal(String prompt, BigDecimal min, BigDecimal max, BigDecimal defaultValue) {
        while (true) {
            String answer = line(prompt + " (" + min + "-" + max + ", Enter = " + defaultValue + ")").trim();
            if (answer.isEmpty()) {
                return defaultValue;
            }
            BigDecimal value = parseDecimal(answer, min, max);
            if (value != null) {
                return value;
            }
        }
    }

    /** A decimal where Enter means "none" (returns null). */
    public BigDecimal optionalDecimal(String prompt, BigDecimal min, BigDecimal max) {
        while (true) {
            String answer = line(prompt + " (" + min + "-" + max + ", Enter = none)").trim();
            if (answer.isEmpty()) {
                return null;
            }
            BigDecimal value = parseDecimal(answer, min, max);
            if (value != null) {
                return value;
            }
        }
    }

    /** The number, or null after printing what is wrong with it. */
    private BigDecimal parseDecimal(String answer, BigDecimal min, BigDecimal max) {
        try {
            BigDecimal value = new BigDecimal(answer);
            if (value.precision() - value.scale() > 9 || value.scale() > 20) {
                println("That number is too large or too precise.");
            } else if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
                println("Please enter a value between " + min + " and " + max + ".");
            } else {
                return value;
            }
        } catch (NumberFormatException e) {
            if (answer.isEmpty()) {
                println("Please type a number.");
            } else {
                println("'" + answer + "' is not a number.");
            }
        }
        return null;
    }

    public boolean confirm(String prompt) {
        while (true) {
            String answer = line(prompt + " (y/n)").trim().toLowerCase(Locale.ROOT);
            if (answer.equals("y") || answer.equals("yes")) {
                return true;
            }
            if (answer.equals("n") || answer.equals("no")) {
                return false;
            }
            println("Please answer y or n.");
        }
    }

    public Path path(String prompt, Path defaultValue) {
        return Path.of(text(prompt, defaultValue.toString()));
    }

    /** Prints a numbered sub-menu with "0. Back" and returns the choice. */
    public int choose(String title, List<String> options) {
        blank();
        println("--- " + title + " ---");
        for (int i = 0; i < options.size(); i++) {
            println(" " + (i + 1) + ". " + options.get(i));
        }
        println(" 0. Back");
        return integer("Choose", 0, options.size());
    }
}
