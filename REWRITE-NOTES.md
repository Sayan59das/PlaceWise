# What was done overnight (26 Nov 2026) - read this first

You asked: make the code as simple as `java_proj`, keep the project working exactly as it is, do not commit.
**Nothing is committed or pushed.** When you are happy, ask Claude to push to main (no Claude contributor lines).

## What changed

The code was rewritten in the plain style of `java_proj`: plain classes with private fields and getters, plain
`if` and `for`, one class per job, **all in one folder**.

| | Before | After |
|---|---|---|
| Java files | 123 in 20 packages | **49 in one package** (`src/main/java/com/placewise/`) |
| Lines (incl. comments) | 9,260 | **6,010** |
| Code lines (no comments/blank) | 6,114 | 5,011 |
| Test files / tests | 33 / 507 | 18 / 394 |

Start reading at `Main.java`, then `PlacementManager.java` (everything the program can do, in one class).
`docs/README.md` section 5 lists every class by job. The explainer PDF `docs/PlaceWise-Code-Explained.pdf` was
regenerated for the new code.

**Honest notes**
- Every feature is still there (MySQL, threads, drive, race demo, what-if, web page...), so it cannot be as small as
  `java_proj`, which does about a tenth of the features. The real code shrank about 18%; the biggest win is
  1 folder instead of 20, and no layers (no services, repositories, records, Optional).
- There is **no abstract class** any more (they were only plumbing). If your syllabus marks need one, ask and one
  can be added back in a natural place.
- `placewise-build-order.png` and `placewise-code-map.png` in the project root show the OLD 20-package structure.
  Nothing links to them; delete or redo them.

## How it was checked (all on the final code)

- `build.bat test`: **394 tests pass** (coverage was 98.6% on the rule/insight/drive classes, measured before Maven was removed).
- **Same behaviour as before:** the old program's output was recorded first (16 terminal sessions through every
  screen and error, 112 web requests on every route, every file it writes) and the new program gave
  **0 differences** (timings, thread order and race luck excluded). The web page's JavaScript was not changed.
- Mutation check: **20 of 20** deliberate bugs caught. Concurrency loop: **10 of 10** runs green.

## Maven removed (29 Nov 2026)

The project no longer uses Maven: `pom.xml`, `mvnw`, `mvnw.cmd` and `.mvn/` are gone. Like `java_proj`, it is now
built with the plain JDK tools:

```text
build.bat                      compile + make target\placewise.jar (with target\lib\ next to it, exactly as before)
build.bat test                 the same + run all 394 tests        (Linux/macOS: sh build.sh, sh build.sh test)
```

- `lib\` holds the MySQL driver (`mysql-connector-j`, `protobuf-java`); `lib\test\` holds JUnit, AssertJ and H2 for
  the tests. They were copied from Maven's local cache, so nothing was downloaded. Commit `lib\` with the code.
- `TestRunner.java` (in `src\test\java`) runs the tests with JUnit's own launcher.
- The jar made by `build.bat` was checked like the rewrite: **0 differences** in every terminal session, web request
  and written file. `run-placewise.bat`, `scripts\loop-concurrency.*` and `scripts\mutation-check.ps1` now call
  `build.bat` / `build.sh`.
- What went with Maven: the JaCoCo coverage report and the 80% coverage gate. The tests are the same 394.
- IntelliJ: the `.idea` folder may still treat the project as a Maven project. If it complains, add `lib\` and
  `lib\test\` as libraries, or just use `build.bat`.

## How to test it

```text
run-placewise.bat              website on http://localhost:8080 (Enter in the terminal stops it)
run-placewise.bat terminal     the text menu
run-placewise.bat test         all 394 tests first, then the website
```

## If you want the old version back

The exact code from before tonight (including the earlier uncommitted simplifications) is saved in
`F:\Projects\PlacementIQ-before-rewrite\` (with `placewise-before-rewrite.jar`). Delete that folder when you no
longer need it. The last pushed version is commit `09dbb2a` on GitHub.

## Careful when committing

- `JAVA_proj/` (your group project folder, with the handout PDF) is inside this folder and untracked: keep it out of the commit.
- This file (`REWRITE-NOTES.md`) is just for you; delete it or leave it out of the commit.
