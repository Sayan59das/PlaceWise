package com.placewise;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConsoleInputTest {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final BigDecimal TEN = BigDecimal.TEN;

    /** A console that reads the given lines and keeps what it prints. */
    static class Scripted {
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final ConsoleInput in;

        Scripted(String... lines) {
            String text = "";
            if (lines.length > 0) {
                text = String.join("\n", lines) + "\n";
            }
            in = new ConsoleInput(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)),
                    new PrintStream(bytes, true, StandardCharsets.UTF_8));
        }

        String output() {
            return bytes.toString(StandardCharsets.UTF_8);
        }
    }

    @Test
    void integerAsksAgainOnTextBlankAndOutOfRangeThenAccepts() {
        Scripted console = new Scripted("abc", "", "  ", "0", "11", "-5", "3.5", "7");
        assertThat(console.in.integer("Pick", 1, 10)).isEqualTo(7);
        assertThat(console.output()).contains("Pick (1-10): ").contains("'abc' is not a whole number.")
                .contains("Please type a number.").contains("Please enter a number in the range 1-10.")
                .contains("'3.5' is not a whole number.");
        assertThat(new Scripted("1").in.integer("Pick", 1, 10)).isEqualTo(1);
        assertThat(new Scripted("10").in.integer("Pick", 1, 10)).isEqualTo(10);
        assertThat(new Scripted("99999999999999999999", "2").in.integer("Pick", 1, 10)).isEqualTo(2);
    }

    @Test
    void integerDefaultIsUsedOnEnterAndHugeRangesSayAtLeast() {
        Scripted console = new Scripted("");
        assertThat(console.in.integer("Pick", 1, 10, 4)).isEqualTo(4);
        assertThat(console.output()).isEqualTo("Pick (1-10, Enter = 4): ");
        assertThat(new Scripted("99", "5").in.integer("Pick", 1, 10, 4)).isEqualTo(5);
        Scripted big = new Scripted("0", "3");
        assertThat(big.in.integer("Company id", 1, Integer.MAX_VALUE)).isEqualTo(3);
        assertThat(big.output()).contains("Company id (at least 1): ").contains("range at least 1.");
    }

    @Test
    void decimalAsksAgainAndKeepsBoundaryValues() {
        Scripted console = new Scripted("x", "", "-0.01", "10.01", "NaN", "1e999999999", "10.00");
        assertThat(console.in.decimal("CGPA", ZERO, TEN)).isEqualTo(new BigDecimal("10.00"));
        assertThat(console.output()).contains("'x' is not a number.").contains("Please type a number.")
                .contains("Please enter a value between 0 and 10.").contains("That number is too large or too precise.");
        assertThat(new Scripted("0").in.decimal("CGPA", ZERO, TEN)).isEqualByComparingTo(ZERO);
    }

    @Test
    void decimalDefaultAndOptionalVariants() {
        assertThat(new Scripted("").in.decimal("CGPA", ZERO, TEN, new BigDecimal("7.25"))).isEqualTo(new BigDecimal("7.25"));
        assertThat(new Scripted("8.5").in.decimal("CGPA", ZERO, TEN, new BigDecimal("7.25"))).isEqualByComparingTo("8.5");
        assertThat(new Scripted("").in.optionalDecimal("Min", ZERO, TEN)).isNull();
        assertThat(new Scripted("abc", "6.5").in.optionalDecimal("Min", ZERO, TEN)).isEqualTo(new BigDecimal("6.5"));
        assertThat(new Scripted("11", "").in.optionalDecimal("Min", ZERO, TEN)).isNull();
    }

    @Test
    void textNeedsContentOrUsesTheDefault() {
        assertThat(new Scripted("", "  ", " Asha ").in.text("Name")).isEqualTo("Asha");
        Scripted keep = new Scripted("");
        assertThat(keep.in.text("Name", "Keep")).isEqualTo("Keep");
        assertThat(keep.output()).isEqualTo("Name [Keep]: ");
        assertThat(new Scripted(" New ").in.text("Name", "Keep")).isEqualTo("New");
        Scripted none = new Scripted("");
        assertThat(none.in.text("Email", "")).isEmpty();
        assertThat(none.output()).isEqualTo("Email: ");
    }

    @Test
    void confirmAcceptsYesAndNoInAnyCase() {
        assertThat(new Scripted("maybe", "", "Y").in.confirm("Sure")).isTrue();
        assertThat(new Scripted("NO").in.confirm("Sure")).isFalse();
        assertThat(new Scripted("yes").in.confirm("Sure")).isTrue();
        assertThat(new Scripted("n").in.confirm("Sure")).isFalse();
        Scripted console = new Scripted("what", "n");
        console.in.confirm("Sure");
        assertThat(console.output()).contains("Sure (y/n): ").contains("Please answer y or n.");
    }

    @Test
    void numberAndPath() {
        assertThat(new Scripted("").in.number("Seed", 42)).isEqualTo(42);
        assertThat(new Scripted("x", "9000000000").in.number("Seed", 42)).isEqualTo(9_000_000_000L);
        assertThat(new Scripted("").in.path("File", Path.of("a", "b.csv"))).isEqualTo(Path.of("a", "b.csv"));
        assertThat(new Scripted("other.csv").in.path("File", Path.of("a"))).isEqualTo(Path.of("other.csv"));
    }

    @Test
    void chooseShowsANumberedMenuWithBack() {
        Scripted console = new Scripted("2");
        assertThat(console.in.choose("Title", List.of("One", "Two"))).isEqualTo(2);
        String nl = System.lineSeparator();
        assertThat(console.output()).isEqualTo(nl + "--- Title ---" + nl + " 1. One" + nl + " 2. Two" + nl + " 0. Back"
                + nl + "Choose (0-2): ");
    }

    @Test
    void theEndOfTheInputIsReportedNotAHangOrACrash() {
        assertThatThrownBy(() -> new Scripted().in.integer("Pick", 1, 10)).isInstanceOf(ConsoleInput.InputEnded.class);
        assertThatThrownBy(() -> new Scripted("abc").in.integer("Pick", 1, 10)).isInstanceOf(ConsoleInput.InputEnded.class);
        assertThatThrownBy(() -> new Scripted().in.line("x")).isInstanceOf(ConsoleInput.InputEnded.class)
                .hasMessage("Input ended");
    }
}
