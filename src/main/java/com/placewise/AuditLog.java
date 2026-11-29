package com.placewise;

import java.io.BufferedWriter;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;

/**
 * Writes one line per event to a file, for example:
 * 2026-11-17T09:14:03.512Z | recruiter-2 | SELECTED | GEN0190 -> Acme Tech: seat available
 *
 * Many threads write at the same time, so log() is synchronized: a whole line is written and flushed
 * while holding the lock, and two lines can never be mixed. The file is opened in append mode,
 * so earlier runs are kept.
 */
public class AuditLog {

    public static final String ELIGIBILITY_CHECK = "ELIGIBILITY_CHECK";
    public static final String APPLICATION = "APPLICATION";
    public static final String SELECTED = "SELECTED";
    public static final String WAITLISTED = "WAITLISTED";
    public static final String REJECTED = "REJECTED";
    public static final String WITHDRAWN = "WITHDRAWN";

    private final Path file;           // null for a log that writes nothing
    private final BufferedWriter writer;
    private boolean closed = false;    // only read and written while holding the lock of "this"

    public AuditLog(Path file) {
        this.file = file;
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            this.writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot open the audit log " + file + ": " + e.getMessage(), e);
        }
    }

    /** A log that throws every line away. Tests may also extend it to record or fail on purpose. */
    protected AuditLog() {
        this.file = null;
        this.writer = null;
    }

    public static AuditLog none() {
        return new AuditLog();
    }

    public Path getFile() {
        return file;
    }

    public synchronized void log(String event, String message) {
        if (file == null) {
            return;
        }
        if (closed) {
            throw new IllegalStateException("The audit log is closed");
        }
        // new-line characters are replaced, so a student name cannot fake a second line
        String line = Instant.now() + " | " + Thread.currentThread().getName() + " | " + event
                + " | " + message.replace('\r', ' ').replace('\n', ' ');
        try {
            writer.write(line);
            writer.newLine();
            writer.flush(); // flush every line, so the backup copy never misses a finished event
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot write to the audit log: " + e.getMessage(), e);
        }
    }

    public synchronized void close() {
        if (file == null || closed) {
            return;
        }
        closed = true;
        try {
            writer.close();
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot close the audit log: " + e.getMessage(), e);
        }
    }

    /** Copies the log file byte by byte (byte streams) to the target file. */
    public static void copy(Path source, Path target) {
        if (!Files.isRegularFile(source)) {
            throw new PlaceWiseException("Nothing to back up: " + source + " does not exist");
        }
        try {
            Path parent = target.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (InputStream in = new FileInputStream(source.toFile());
                 OutputStream out = new FileOutputStream(target.toFile())) {
                byte[] buffer = new byte[8192];
                int read = in.read(buffer);
                while (read != -1) {
                    out.write(buffer, 0, read);
                    read = in.read(buffer);
                }
            }
        } catch (IOException e) {
            throw new PlaceWiseException("Backup of " + source + " failed: " + e.getMessage(), e);
        }
    }
}
