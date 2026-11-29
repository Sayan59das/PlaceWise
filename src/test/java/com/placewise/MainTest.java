package com.placewise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The whole program, started with command-line options. */
@Timeout(120)
class MainTest {

    @TempDir
    Path tmp;

    private int exitCode;
    private String output;

    private void run(String input, String... args) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        exitCode = Main.run(args, new ByteArrayInputStream(input.getBytes(StandardCharsets.UTF_8)),
                new PrintStream(bytes, true, StandardCharsets.UTF_8));
        output = bytes.toString(StandardCharsets.UTF_8);
    }

    private Path propertiesFor(String url) throws IOException {
        Path file = tmp.resolve("db.properties");
        Files.writeString(file, "db.url=" + url + "\ndb.user=sa\ndb.password=\n");
        return file;
    }

    private static int count(String url, String table) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Test
    void helpPrintsTheUsageAndSucceeds() {
        run("", "--help");
        assertThat(exitCode).isZero();
        assertThat(output).isEqualTo(Main.USAGE + System.lineSeparator());
        run("", "-h");
        assertThat(exitCode).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"--bogus", "--db", "--data-dir", "--port"})
    void badArgumentsPrintTheUsageAndReturnTwo(String argument) {
        run("", argument);
        assertThat(exitCode).isEqualTo(2);
        assertThat(output).contains("Usage:");
    }

    @Test
    void dbAndNoDbTogetherAreRefused() {
        run("", "--db", "x.properties", "--no-db");
        assertThat(exitCode).isEqualTo(2);
        assertThat(output).startsWith("Use either --db or --no-db, not both");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "-1", "70000"})
    void aBadPortPrintsTheUsageAndReturnsTwo(String port) {
        run("", "--no-db", "--web", "--port", port);
        assertThat(exitCode).isEqualTo(2);
        assertThat(output).contains("--port needs a number between 0 and 65535").contains("--web");
    }

    @Test
    void aMissingDbFileFailsClearlyWithATip() {
        run("0\n", "--db", tmp.resolve("absent.properties").toString(), "--data-dir", tmp.resolve("d").toString());
        assertThat(exitCode).isEqualTo(2);
        assertThat(output).contains("Cannot continue: Cannot read database settings").contains("run with --no-db");
    }

    @Test
    void anUnreachableDatabaseFailsAtStartUpNotInTheMiddleOfAMenu() throws IOException {
        Path props = propertiesFor("jdbc:h2:tcp://localhost:1/nothing");
        run("0\n", "--db", props.toString(), "--data-dir", tmp.resolve("d").toString());
        assertThat(exitCode).isEqualTo(2);
        assertThat(output).contains("Cannot continue: Cannot connect to the database (DbConfig[");
    }

    @Test
    void noDbModeRunsAndShutsDownWithAnAuditBackup() throws IOException {
        Path data = tmp.resolve("data");
        run("0\n", "--no-db", "--data-dir", data.toString());
        assertThat(exitCode).isZero();
        assertThat(output).startsWith("PlaceWise - storage: in-memory (data is lost on exit); data folder: " + data)
                .contains("Goodbye.").contains("Audit log backed up to " + data.resolve("audit-backup.log"));
        assertThat(Files.readAllBytes(data.resolve("audit-backup.log"))).isEqualTo(Files.readAllBytes(data.resolve("audit.log")));
        run("", "--no-db", "--data-dir", data.toString());
        assertThat(exitCode).isZero();
        assertThat(output).contains("Input ended - shutting down.");
    }

    @Test
    void webModeStartsTheBrowserVersionAndStopsCleanlyWhenEnterIsPressed() {
        Path data = tmp.resolve("data");
        run("\n", "--no-db", "--web", "--port", "0", "--data-dir", data.toString());
        assertThat(exitCode).isZero();
        assertThat(output).contains("PlaceWise web version: open http://localhost:").contains("Web server stopped.")
                .contains("Audit log backed up to").doesNotContain("===== PlaceWise"); // no terminal menu in web mode
        assertThat(data.resolve("audit-backup.log")).exists();
    }

    @Test
    void endToEndOnADatabaseImportDriveReportAndDataKeptAcrossRestarts() throws Exception {
        String url = new StorageTest.CountingDatabase().url();
        Path props = propertiesFor(url);
        Path data = tmp.resolve("data");
        String students = Path.of("sample-data", "students.csv").toString();
        String companies = Path.of("sample-data", "companies.csv").toString();
        String rejects = tmp.resolve("rejects.csv").toString();
        String script = String.join("\n",
                "9", "1", students, rejects, "2", companies, rejects, "0",            // import both sample files
                "3", "3", "1", "0",                                                     // all students vs company 1
                "7", "2", "3", "11", "0",                                               // drive on stored data
                "8", "4", "0", "0",                                                     // overall summary on screen
                "0") + "\n";
        run(script, "--db", props.toString(), "--data-dir", data.toString());
        assertThat(exitCode).isZero();
        assertThat(output).contains("PlaceWise - storage: database;").contains("Imported 50 of 50 rows; 0 rejected")
                .contains("Imported 5 of 5 rows; 0 rejected").contains("Invariants: ALL HOLD")
                .contains("Results saved").contains("Students placed:").contains("Placement percentage")
                .contains("Goodbye.");
        assertThat(count(url, "students")).isEqualTo(50);
        assertThat(count(url, "companies")).isEqualTo(5);
        assertThat(count(url, "applications")).isPositive();
        assertThat(count(url, "company_branches")).isEqualTo(9); // 2 + 3 + 0 + 2 + 2
        List<String> auditLines = Files.readAllLines(data.resolve("audit.log"));
        assertThat(auditLines).anyMatch(l -> l.contains("| ELIGIBILITY_CHECK |"))
                .anyMatch(l -> l.contains("| APPLICATION |")).anyMatch(l -> l.contains("| SELECTED |"));
        run("1\n6\n\n0\n0\n", "--db", props.toString(), "--data-dir", data.toString());
        assertThat(exitCode).isZero();
        assertThat(output).contains("CU2501").contains("CU2550");
    }
}
