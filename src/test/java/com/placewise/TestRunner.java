package com.placewise;

import org.junit.platform.launcher.Launcher;
import org.junit.platform.launcher.TagFilter;
import org.junit.platform.launcher.core.LauncherDiscoveryRequestBuilder;
import org.junit.platform.launcher.core.LauncherFactory;
import org.junit.platform.launcher.listeners.SummaryGeneratingListener;
import org.junit.platform.launcher.listeners.TestExecutionSummary;

import java.io.PrintWriter;

import static org.junit.platform.engine.discovery.DiscoverySelectors.selectClass;
import static org.junit.platform.engine.discovery.DiscoverySelectors.selectPackage;

/**
 * Runs the JUnit tests without Maven (build.bat test calls it).
 *
 *   TestRunner                          every test in com.placewise
 *   TestRunner --tag concurrency        only the tests tagged "concurrency"
 *   TestRunner StorageTest,MainTest     only these test classes
 *
 * It prints every failure, then one line "Tests run: N, Failures: F, Skipped: S",
 * and ends with exit code 0 when everything passed, 1 otherwise.
 */
public class TestRunner {

    public static void main(String[] args) {
        LauncherDiscoveryRequestBuilder request = LauncherDiscoveryRequestBuilder.request();
        boolean classChosen = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--tag") && i + 1 < args.length) {
                i++;
                request.filters(TagFilter.includeTags(args[i]));
            } else {
                for (String name : args[i].split(",")) {
                    if (!name.isBlank()) {
                        // "StorageTest*" also means StorageTest: its nested test classes run with it anyway
                        request.selectors(selectClass("com.placewise." + name.trim().replace("*", "")));
                        classChosen = true;
                    }
                }
            }
        }
        if (!classChosen) {
            request.selectors(selectPackage("com.placewise"));
        }

        SummaryGeneratingListener listener = new SummaryGeneratingListener();
        Launcher launcher = LauncherFactory.create();
        launcher.execute(request.build(), listener);

        TestExecutionSummary summary = listener.getSummary();
        PrintWriter out = new PrintWriter(System.out, true);
        summary.printFailuresTo(out, 25);
        long failures = summary.getTestsFailedCount() + summary.getTestsAbortedCount()
                + summary.getContainersFailedCount();
        out.println("Tests run: " + summary.getTestsStartedCount() + ", Failures: " + failures
                + ", Skipped: " + summary.getTestsSkippedCount());
        if (failures == 0) {
            System.exit(0);
        }
        System.exit(1);
    }
}
