package com.placewise;

import java.io.InputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Starts PlaceWise: reads the command-line options, opens the storage, then runs the terminal menu
 * or (with --web) the browser version. try-with-resources closes everything at the end, even after an error.
 */
public class Main {

    public static final int DEFAULT_PORT = 8080;
    public static final String USAGE = "Usage: java -jar placewise.jar [options]\n"
            + "  --db FILE        use the MySQL settings in FILE (default: ./db.properties if it exists)\n"
            + "  --no-db          keep everything in memory (nothing is saved)\n"
            + "  --data-dir DIR   folder for audit log, reports, rejects (default: placewise-data)\n"
            + "  --web            start the browser version instead of the terminal menu\n"
            + "  --port N         port of the browser version (default: 8080)\n"
            + "  --help           show this text";

    public static void main(String[] args) {
        System.exit(run(args, System.in, System.out));
    }

    /** The streams are parameters, so tests can feed scripted input and read the output. Returns the exit code. */
    public static int run(String[] args, InputStream in, PrintStream out) {
        boolean noDb = false;
        boolean help = false;
        boolean web = false;
        int port = DEFAULT_PORT;
        Path dbFile = null;
        Path dataDir = Path.of("placewise-data");
        try {
            for (int i = 0; i < args.length; i++) {
                String option = args[i];
                if (option.equals("--no-db")) {
                    noDb = true;
                } else if (option.equals("--help") || option.equals("-h")) {
                    help = true;
                } else if (option.equals("--web")) {
                    web = true;
                } else if (option.equals("--port")) {
                    i++;                                   // the value is the next argument
                    port = parsePort(valueAt(args, i, option));
                } else if (option.equals("--db")) {
                    i++;
                    dbFile = Path.of(valueAt(args, i, option));
                } else if (option.equals("--data-dir")) {
                    i++;
                    dataDir = Path.of(valueAt(args, i, option));
                } else {
                    throw new IllegalArgumentException("Unknown option: " + option);
                }
            }
            if (noDb && dbFile != null) {
                throw new IllegalArgumentException("Use either --db or --no-db, not both");
            }
        } catch (IllegalArgumentException e) {
            out.println(e.getMessage());
            out.println(USAGE);
            return 2;
        }
        if (help) {
            out.println(USAGE);
            return 0;
        }
        try (PlacementManager manager = new PlacementManager(openStorage(noDb, dbFile, out), dataDir)) {
            out.println("PlaceWise - storage: " + manager.storageDescription() + "; data folder: " + dataDir);
            if (web) {
                WebServer.runUntilEnter(manager, port, in, out);              // the browser version
            } else {
                new MainMenu(new ConsoleInput(in, out), manager).run();      // the terminal version
            }
            out.println("Audit log backed up to " + manager.backupAudit());
            return 0;
        } catch (PlaceWiseException e) {
            out.println("Cannot continue: " + e.getMessage());
            if (!noDb) {
                out.println("Tip: run with --no-db to try the program without a database.");
            }
            return 2;
        }
    }

    private static String valueAt(String[] args, int index, String option) {
        if (index >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[index];
    }

    private static int parsePort(String text) {
        try {
            int port = Integer.parseInt(text);
            if (port >= 0 && port <= 65_535) {
                return port;
            }
        } catch (NumberFormatException e) {
            // handled below
        }
        throw new IllegalArgumentException("--port needs a number between 0 and 65535");
    }

    /** Memory for --no-db or when there is no db.properties; otherwise MySQL, checked and ready. */
    private static Storage openStorage(boolean noDb, Path dbFile, PrintStream out) {
        if (noDb) {
            return new MemoryStorage();
        }
        Path file = dbFile;
        if (file == null) {
            file = Path.of("db.properties");
            if (!Files.exists(file)) {
                out.println("No db.properties found: running with in-memory storage (copy db.properties.example "
                        + "to db.properties to use MySQL).");
                return new MemoryStorage();
            }
        }
        DatabaseStorage database = DatabaseStorage.load(file);
        database.verify();       // fail now, with a clear message, not in the middle of a menu action
        database.createTables(); // the tables exist after the first start
        return database;
    }
}
