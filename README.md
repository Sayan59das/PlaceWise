# PlaceWise - Student Placement Eligibility Checker

Java 25 / plain JDBC backend with a React frontend (course project 25CSE0202, Chitkara University).
Building needs Java 25+ and Node.js 22.12+. The packaged app runs with Java alone.

```text
build.bat test                                  # build + all 394 tests   (Linux/macOS: sh build.sh test)
java -jar target\placewise.jar --no-db          # terminal menu, without a database (the backup for a live demo)
java -jar target\placewise.jar --no-db --web    # browser version: open http://localhost:8080/ (Enter stops it)
run-placewise.bat                               # Windows shortcut: builds if needed, starts the website, opens the browser
run-placewise.bat terminal | test               # the text menu | run all tests first, then start the website
```

Everything else - setup with MySQL, the menu, rules, architecture, the five-minute demo, test evidence, viva questions -
is in [`docs/`](docs/README.md).

React source is in `frontend/`; Java remains in `src/main/java/`. The build scripts compile the frontend
and package it with the Java server. The existing web files are retained as a reference.
For frontend development, see [frontend/README.md](frontend/README.md).
