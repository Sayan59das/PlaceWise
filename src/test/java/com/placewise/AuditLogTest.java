package com.placewise;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuditLogTest {

    @TempDir
    Path tmp;

    @Test
    void aLineHasTimestampThreadEventAndMessage() throws Exception {
        Path file = tmp.resolve("audit.log");
        AuditLog log = new AuditLog(file);
        Thread t = new Thread(() -> log.log(AuditLog.SELECTED, "R1 -> Acme"), "recruiter-9");
        t.start();
        t.join();
        log.close();
        List<String> lines = Files.readAllLines(file);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).matches("\\d{4}-\\d{2}-\\d{2}T[\\d:.]+Z \\| recruiter-9 \\| SELECTED \\| R1 -> Acme");
    }

    @Test
    void lineBreaksInAMessageCannotForgeExtraLogLines() throws IOException {
        Path file = tmp.resolve("audit.log");
        AuditLog log = new AuditLog(file);
        log.log(AuditLog.APPLICATION, "evil\n2026-01-01T00:00:00Z | admin | SELECTED | forged\r\nmore");
        log.close();
        assertThat(Files.readAllLines(file)).hasSize(1);
    }

    @Test
    void theLogIsAppendOnlyAcrossRuns() throws IOException {
        Path file = tmp.resolve("sub/dir/audit.log"); // parent folders are created on demand
        AuditLog first = new AuditLog(file);
        first.log(AuditLog.APPLICATION, "one");
        first.close();
        AuditLog second = new AuditLog(file);
        second.log(AuditLog.WITHDRAWN, "two");
        assertThat(second.getFile()).isEqualTo(file);
        second.close();
        List<String> lines = Files.readAllLines(file);
        assertThat(lines).hasSize(2);
        assertThat(lines.get(0)).endsWith("| APPLICATION | one");
        assertThat(lines.get(1)).endsWith("| WITHDRAWN | two");
    }

    @Test
    void loggingAfterCloseIsAnErrorAndCloseCanBeCalledTwice() {
        AuditLog log = new AuditLog(tmp.resolve("audit.log"));
        log.close();
        log.close();
        assertThatThrownBy(() -> log.log(AuditLog.APPLICATION, "late")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anUnopenableLogFileFailsClearly() throws IOException {
        Path blocker = tmp.resolve("afile");
        Files.writeString(blocker, "x");
        assertThatThrownBy(() -> new AuditLog(blocker.resolve("audit.log")))
                .isInstanceOf(PlaceWiseException.class).hasMessageContaining("Cannot open the audit log");
    }

    @Test
    void theNoneLogAcceptsEverything() {
        AuditLog none = AuditLog.none();
        none.log(AuditLog.SELECTED, "ignored");
        none.close();
        none.log(AuditLog.SELECTED, "still ignored");
        assertThat(none.getFile()).isNull();
    }

    @Test
    @Timeout(60)
    void eightThreadsWritingNeverInterleaveOrLoseLines() throws Exception {
        Path file = tmp.resolve("audit.log");
        int threads = 8;
        int perThread = 1_000;
        Pattern linePattern = Pattern.compile("^\\S+ \\| writer-(\\d) \\| (APPLICATION|SELECTED) \\| payload-(\\d)-(\\d+)-x{40}$");
        AuditLog log = new AuditLog(file);
        StartGate gate = new StartGate();
        List<Thread> workers = new ArrayList<>();
        for (int t = 0; t < threads; t++) {
            int id = t;
            Thread worker = new Thread(() -> {
                try {
                    gate.awaitOpen();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < perThread; i++) {
                    String event = AuditLog.SELECTED;
                    if (i % 2 == 0) {
                        event = AuditLog.APPLICATION;
                    }
                    log.log(event, "payload-" + id + "-" + i + "-" + "x".repeat(40));
                }
            }, "writer-" + id);
            workers.add(worker);
            worker.start();
        }
        gate.open();
        for (Thread worker : workers) {
            worker.join();
        }
        log.close();
        List<String> lines = Files.readAllLines(file);
        assertThat(lines).hasSize(threads * perThread);
        Set<String> payloads = new HashSet<>();
        for (String text : lines) {
            Matcher matcher = linePattern.matcher(text);
            assertThat(matcher.matches()).as("intact line: %s", text).isTrue();
            assertThat(matcher.group(1)).isEqualTo(matcher.group(3));
            payloads.add(matcher.group(3) + "-" + matcher.group(4));
        }
        assertThat(payloads).hasSize(threads * perThread); // nothing lost, nothing duplicated
    }

    @Test
    void backupIsAByteForByteCopyLargerThanTheBuffer() throws IOException {
        Path source = tmp.resolve("source.bin");
        byte[] data = new byte[20_001];
        new Random(1).nextBytes(data);
        Files.write(source, data);
        Path target = tmp.resolve("backups/copy.bin");
        AuditLog.copy(source, target);
        assertThat(Files.readAllBytes(target)).isEqualTo(data);
    }

    @Test
    void backupOfAnEmptyFileOverwritesAnOldBackup() throws IOException {
        Path source = tmp.resolve("empty.log");
        Files.createFile(source);
        Path target = tmp.resolve("old.bak");
        Files.writeString(target, "stale content that must disappear");
        AuditLog.copy(source, target);
        assertThat(Files.size(target)).isZero();
    }

    @Test
    void backupProblemsFailClearly() throws IOException {
        assertThatThrownBy(() -> AuditLog.copy(tmp.resolve("missing.log"), tmp.resolve("x.bak")))
                .isInstanceOf(PlaceWiseException.class).hasMessageContaining("Nothing to back up");
        Path source = tmp.resolve("a.log");
        Files.writeString(source, "x");
        Path blocker = tmp.resolve("afile");
        Files.writeString(blocker, "x");
        assertThatThrownBy(() -> AuditLog.copy(source, blocker.resolve("b.bak")))
                .isInstanceOf(PlaceWiseException.class).hasMessageContaining("Backup of");
    }

    @Test
    void aLiveLogCanBeBackedUpAndTheCopyHoldsEveryFinishedLine() throws IOException {
        Path file = tmp.resolve("audit.log");
        AuditLog log = new AuditLog(file);
        for (int i = 0; i < 50; i++) {
            log.log(AuditLog.APPLICATION, "n" + i);
        }
        AuditLog.copy(file, tmp.resolve("audit.bak"));
        log.close();
        assertThat(Files.readAllLines(tmp.resolve("audit.bak"))).hasSize(50);
    }
}
