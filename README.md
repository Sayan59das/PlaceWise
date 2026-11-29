# PlaceWise - Student Placement Eligibility Checker

Java 25 / plain JDBC console application (course project 25CSE0202, Chitkara University). No build tool is
needed: `build.bat` uses only the JDK.

```text
build.bat test                                  # build + all 394 tests   (Linux/macOS: sh build.sh test)
java -jar target\placewise.jar --no-db          # terminal menu, without a database (the backup for a live demo)
java -jar target\placewise.jar --no-db --web    # browser version: open http://localhost:8080/ (Enter stops it)
run-placewise.bat                               # Windows shortcut: builds if needed, starts the website, opens the browser
run-placewise.bat terminal | test               # the text menu | run all tests first, then start the website
```

Everything else - setup with MySQL, the menu, rules, architecture, the five-minute demo, test evidence, viva questions -
is in [`docs/`](docs/README.md).
