package com.placewise;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Form, Json and the web server, talked to over real HTTP. */
@Timeout(120)
class WebTest {

    // ------------------------------------------------------------------ Form

    @Test
    void formNamesAndValuesAreSplitAndDecoded() {
        Form form = Form.parse("rollNo=cu2501&name=Aarav+Sharma&branches=CSE%2C+IT&note=50%25");
        assertThat(form.text("rollNo")).isEqualTo("cu2501");
        assertThat(form.text("name")).isEqualTo("Aarav Sharma");
        assertThat(form.text("branches")).isEqualTo("CSE, IT");
        assertThat(form.text("note")).isEqualTo("50%");
        assertThat(Form.parse(null).text("anything")).isEmpty();
        assertThat(Form.parse("").text("anything")).isEmpty();
        assertThat(Form.parse("email=&flag").text("email")).isEmpty();
        assertThat(Form.parse("email=&flag").text("flag")).isEmpty();
        assertThat(Form.parse("name=++padded++").text("name")).isEqualTo("padded");
        assertThatThrownBy(() -> Form.parse("name=%G1")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void formNumbersDefaultsAndMessages() {
        Form form = Form.parse("semester=6&seed=9000000000&cgpa=7.85&page=&bad=abc&id=1.5&word=eight");
        assertThat(form.integer("semester")).isEqualTo(6);
        assertThat(form.number("seed")).isEqualTo(9_000_000_000L);
        assertThat(form.decimal("cgpa")).isEqualByComparingTo("7.85");
        assertThat(form.integer("page", 1)).isEqualTo(1);
        assertThat(form.number("missing", 42L)).isEqualTo(42L);
        assertThat(form.decimal("minCgpa", null)).isNull();
        assertThat(form.decimal("cgpaIncrease", BigDecimal.ZERO)).isEqualByComparingTo("0");
        assertThatThrownBy(() -> form.integer("missing")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Please fill in missing");
        assertThatThrownBy(() -> form.integer("bad")).hasMessage("'abc' is not a whole number (bad)");
        assertThatThrownBy(() -> form.number("id")).hasMessage("'1.5' is not a whole number (id)");
        assertThatThrownBy(() -> form.decimal("word")).hasMessage("'eight' is not a number (word)");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1e999999999", "12345678901", "0.000000000000000000001"})
    void absurdDecimalsAreRefusedBeforeTheyCostMemory(String text) {
        assertThatThrownBy(() -> Form.parse("cgpa=" + text).decimal("cgpa")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("'" + text + "' is too large or too precise (cgpa)");
    }

    // ------------------------------------------------------------------ Json

    @Test
    void jsonWritesSimpleValuesAndKeepsDecimals() {
        assertThat(Json.write(null)).isEqualTo("null");
        assertThat(Json.write("CU2501")).isEqualTo("\"CU2501\"");
        assertThat(Json.write(42)).isEqualTo("42");
        assertThat(Json.write(7L)).isEqualTo("7");
        assertThat(Json.write(true)).isEqualTo("true");
        assertThat(Json.write(new BigDecimal("8.00"))).isEqualTo("8.00");
        assertThat(Json.write(new BigDecimal("1E+1"))).isEqualTo("10");
        assertThat(Json.write(ApplicationStatus.WAITLISTED)).isEqualTo("\"WAITLISTED\"");
        assertThat(Json.write(Path.of("reports"))).isEqualTo("\"reports\"");
    }

    @Test
    void jsonEscapesTextAndNestsListsAndMapsInOrder() {
        assertThat(Json.write("say \"hi\"")).isEqualTo("\"say \\\"hi\\\"\"");
        assertThat(Json.write("C:\\data\\rejects.csv")).isEqualTo("\"C:\\\\data\\\\rejects.csv\"");
        assertThat(Json.write("line1\nline2\ttab\r")).isEqualTo("\"line1\\nline2\\ttab\\r\"");
        assertThat(Json.write("bell\u0007")).isEqualTo("\"bell\\u0007\"");
        assertThat(Json.write("<script>")).isEqualTo("\"<script>\""); // the page escapes HTML, not this class
        Map<String, Object> student = new LinkedHashMap<>();
        student.put("rollNo", "CU2501");
        student.put("cgpa", new BigDecimal("9.42"));
        student.put("email", null);
        student.put("tags", List.of("a", "b"));
        assertThat(Json.write(student)).isEqualTo("{\"rollNo\":\"CU2501\",\"cgpa\":9.42,\"email\":null,\"tags\":[\"a\",\"b\"]}");
        assertThat(Json.write(List.of(1, List.of(2, 3)))).isEqualTo("[1,[2,3]]");
        assertThat(Json.write(new ArrayList<>())).isEqualTo("[]");
        assertThat(Json.write(new LinkedHashMap<>())).isEqualTo("{}");
    }

    // ------------------------------------------------------------------ the server

    @TempDir
    Path tmp;

    private PlacementManager app;
    private WebServer server;
    private HttpClient client;
    private String base;
    private int status;
    private String contentType;
    private String body;

    @BeforeEach
    void setUp() {
        app = new PlacementManager(new MemoryStorage(), tmp.resolve("data"));
        server = new WebServer(app, 0, new PrintStream(OutputStream.nullOutputStream()));
        server.start();
        client = HttpClient.newHttpClient();
        base = "http://127.0.0.1:" + server.port();
    }

    @AfterEach
    void tearDown() {
        client.close();
        server.stop();
        app.close();
    }

    private String get(String path) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(base + path)).GET());
    }

    private String post(String path, String... namesAndValues) throws IOException, InterruptedException {
        return send(HttpRequest.newBuilder(URI.create(base + path)).header("X-PlaceWise", "1")
                .POST(HttpRequest.BodyPublishers.ofString(encode(namesAndValues))));
    }

    private String send(HttpRequest.Builder request) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        status = response.statusCode();
        contentType = response.headers().firstValue("Content-Type").orElse("");
        body = response.body();
        return body;
    }

    private static String encode(String... namesAndValues) {
        StringBuilder form = new StringBuilder();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            if (i > 0) {
                form.append('&');
            }
            form.append(namesAndValues[i]).append('=').append(URLEncoder.encode(namesAndValues[i + 1], StandardCharsets.UTF_8));
        }
        return form.toString();
    }

    private void loadSampleData() throws IOException, InterruptedException {
        assertThat(post("/api/import/sample", "sample", "students")).contains("Imported 50 of 50 rows");
        assertThat(post("/api/import/sample", "sample", "companies")).contains("Imported 5 of 5 rows");
    }

    @Test
    void thePageAndItsFilesAreServedFromTheJar() throws Exception {
        String page = get("/");
        assertThat(status).isEqualTo(200);
        assertThat(contentType).startsWith("text/html");
        assertThat(page).contains("<title>PlaceWise · Placement workspace</title>").contains("js/app.js");
        assertThat(get("/index.html")).isEqualTo(page);
        get("/style.css");
        assertThat(contentType).startsWith("text/css");
        get("/js/app.js");
        assertThat(contentType).startsWith("text/javascript");
        get("/fonts/archivo.woff2");
        assertThat(contentType).isEqualTo("font/woff2");
    }

    @Test
    void nothingOutsideTheWebFolderCanBeRead() throws Exception {
        for (String path : List.of("/missing.js", "/../pom.xml", "/js/../../pom.xml", "/fonts/OFL-patrick-hand-sc.txt")) {
            assertThat(get(path)).isEqualTo("Not found");
            assertThat(status).as(path).isEqualTo(404);
        }
    }

    @Test
    void anUnknownApiCallAnswers404AsJson() throws Exception {
        get("/api/nothing");
        assertThat(status).isEqualTo(404);
        assertThat(contentType).startsWith("application/json");
        assertThat(body).isEqualTo("{\"error\":\"No such API call: GET /api/nothing\",\"problems\":[]}");
    }

    @Test
    void aPostWithoutThePageHeaderIsRefusedAndChangesNothing() throws Exception {
        send(HttpRequest.newBuilder(URI.create(base + "/api/import/sample"))
                .POST(HttpRequest.BodyPublishers.ofString("sample=students")));
        assertThat(status).isEqualTo(403);
        assertThat(get("/api/students")).contains("\"students\":[]");
    }

    @Test
    void aPortThatIsTakenFailsWithAReadableMessage() {
        PrintStream quiet = new PrintStream(OutputStream.nullOutputStream());
        assertThatThrownBy(() -> new WebServer(app, server.port(), quiet)).isInstanceOf(PlaceWiseException.class)
                .hasMessageContaining("Cannot start the web server on port " + server.port()).hasMessageContaining("--port");
    }

    @Test
    void anEmptyApplicationHasAnEmptyOverview() throws Exception {
        assertThat(get("/api/overview")).startsWith("{\"storage\":\"in-memory (data is lost on exit)\",\"summary\":{")
                .contains("\"totalStudents\":0").contains("\"branches\":[]");
    }

    @Test
    void aStudentCanBeAddedFoundUpdatedAndDeleted() throws Exception {
        assertThat(post("/api/students/add", "rollNo", "cu9001", "name", "Demo Student", "branch", "cse",
                "semester", "6", "cgpa", "7.49", "activeBacklogs", "1", "email", ""))
                .isEqualTo("{\"message\":\"Added CU9001 - Demo Student.\"}");
        assertThat(status).isEqualTo(200);
        assertThat(get("/api/students?search=demo")).isEqualTo("{\"students\":[{\"rollNo\":\"CU9001\",\"name\":\"Demo Student\","
                + "\"branch\":\"CSE\",\"semester\":6,\"cgpa\":7.49,\"activeBacklogs\":1,\"email\":null}],\"sort\":\"ROLL_NO\"}");
        assertThat(post("/api/students/update", "rollNo", "CU9001", "name", "Demo Student", "branch", "IT",
                "semester", "7", "cgpa", "8", "activeBacklogs", "0", "email", "demo@example.edu")).contains("Updated CU9001.");
        assertThat(get("/api/students")).contains("\"branch\":\"IT\"").contains("\"cgpa\":8.00")
                .contains("\"email\":\"demo@example.edu\"");
        assertThat(post("/api/students/delete", "rollNo", "cu9001")).contains("Deleted CU9001 - Demo Student.");
        assertThat(get("/api/students")).doesNotContain("CU9001");
    }

    @Test
    void aBadStudentIsRefusedWithEveryProblemListed() throws Exception {
        post("/api/students/add", "rollNo", "cu9001", "name", "", "branch", "cse", "semester", "9", "cgpa", "11",
                "activeBacklogs", "1", "email", "not-an-email");
        assertThat(status).isEqualTo(400);
        assertThat(body).isEqualTo("{\"error\":\"Invalid student: Name must not be blank; Semester must be between 1 and 8; "
                + "CGPA must be between 0.00 and 10.00; Email address is not valid\",\"problems\":[\"Name must not be blank\","
                + "\"Semester must be between 1 and 8\",\"CGPA must be between 0.00 and 10.00\",\"Email address is not valid\"]}");
        assertThat(get("/api/students")).doesNotContain("CU9001");
    }

    @Test
    void lettersInANumberADuplicateAndAMissingStudentAreErrorsNotCrashes() throws Exception {
        post("/api/students/add", "rollNo", "cu9001", "name", "X", "branch", "cse", "semester", "abc", "cgpa", "7",
                "activeBacklogs", "0");
        assertThat(status).isEqualTo(400);
        assertThat(body).isEqualTo("{\"error\":\"'abc' is not a whole number (semester)\",\"problems\":[]}");
        post("/api/students/add", "rollNo", "cu9001", "name", "X", "branch", "cse", "semester", "6", "cgpa", "7",
                "activeBacklogs", "0");
        post("/api/students/add", "rollNo", "CU9001", "name", "Y", "branch", "cse", "semester", "6", "cgpa", "7",
                "activeBacklogs", "0");
        assertThat(status).isEqualTo(400);
        assertThat(body).isEqualTo("{\"error\":\"Roll number already exists: CU9001\",\"problems\":[]}");
        post("/api/students/delete", "rollNo", "nobody");
        assertThat(status).isEqualTo(400);
        assertThat(body).contains("No student with roll number NOBODY");
    }

    @Test
    void aCompanyCanBeAddedUpdatedAndDeleted() throws Exception {
        assertThat(post("/api/companies/add", "name", "Demo Corp", "minCgpa", "7.5", "maxBacklogs", "1",
                "branches", "cse, it", "packageLpa", "10", "seats", "2")).contains("Added company 1 - Demo Corp.");
        assertThat(get("/api/companies")).isEqualTo("{\"companies\":[{\"id\":1,\"name\":\"Demo Corp\",\"minCgpa\":7.50,"
                + "\"maxBacklogs\":1,\"branches\":[\"CSE\",\"IT\"],\"branchesLabel\":\"CSE, IT\",\"packageLpa\":10.00,\"seats\":2}]}");
        assertThat(post("/api/companies/update", "id", "1", "name", "Demo Corp", "minCgpa", "8", "maxBacklogs", "0",
                "branches", "all", "packageLpa", "12.5", "seats", "3")).contains("Updated company 1 - Demo Corp.");
        assertThat(get("/api/companies")).contains("\"branches\":[]").contains("\"branchesLabel\":\"ALL\"")
                .contains("\"packageLpa\":12.50");
        post("/api/companies/add", "name", "", "minCgpa", "12", "maxBacklogs", "0", "branches", "", "packageLpa", "5",
                "seats", "0");
        assertThat(status).isEqualTo(400);
        assertThat(body).contains("Company name must not be blank").contains("Seats must be greater than zero");
        assertThat(post("/api/companies/delete", "id", "1")).contains("Deleted Demo Corp (and its applications).");
        assertThat(get("/api/companies")).isEqualTo("{\"companies\":[]}");
    }

    @Test
    void eligibilityOfAStudentShowsWhichCriteriaFailAndTheExactGap() throws Exception {
        loadSampleData();
        String json = get("/api/eligibility/student?rollNo=cu2520"); // CSE, CGPA 7.85, 1 backlog
        assertThat(json).contains("\"name\":\"Tara Menon\"");
        assertThat(json).contains("\"name\":\"Acme Technologies\"").contains("\"eligible\":false,\"cgpaFails\":true,"
                + "\"backlogsFail\":true,\"branchFails\":false,\"remark\":\"Needs +0.15 CGPA and 1 fewer backlog\"");
        assertThat(json).contains("\"eligible\":true,\"cgpaFails\":false,\"backlogsFail\":false,\"branchFails\":false,"
                + "\"remark\":\"Eligible: meets every criterion\"");
        assertThat(json).contains("\"branchFails\":true,\"remark\":\"Branch CSE is not allowed (allowed: ECE, ME)\"");
        assertThat(Files.readString(tmp.resolve("data").resolve("audit.log")))
                .contains("ELIGIBILITY_CHECK | CU2520 vs Acme Technologies -> NOT ELIGIBLE");
    }

    @Test
    void eligibilityForACompanyChecksEveryStudent() throws Exception {
        loadSampleData();
        assertThat(get("/api/eligibility/company?companyId=1")).contains("\"company\":{\"id\":1,\"name\":\"Acme Technologies\"")
                .contains("\"rollNo\":\"CU2501\"").contains("\"rollNo\":\"CU2550\"");
        assertThat(status).isEqualTo(200);
        get("/api/eligibility/company?companyId=99");
        assertThat(status).isEqualTo(400);
    }

    @Test
    void theRankedListIsFilteredAndPaged() throws Exception {
        loadSampleData();
        assertThat(get("/api/ranked?companyId=1&page=1&pageSize=3")).contains("\"total\":11")
                .contains("\"rollNo\":\"CU2501\"").contains("\"rank\":3").doesNotContain("\"rank\":4");
        assertThat(get("/api/ranked?companyId=1&page=2&pageSize=3")).contains("\"rank\":4").doesNotContain("\"rank\":3}");
        assertThat(get("/api/ranked?companyId=1&branch=it&minCgpa=8.5")).contains("\"total\":2")
                .contains("Vivaan Singh").contains("Ishita Kapoor").doesNotContain("Aarav Sharma");
        get("/api/ranked?companyId=1&page=0");
        assertThat(status).isEqualTo(400);
        assertThat(body).contains("page and pageSize must be at least 1");
    }

    @Test
    void whyNotAndWhatIfComeFromTheSameRules() throws Exception {
        loadSampleData();
        assertThat(get("/api/explain?rollNo=CU2520")).contains("\"companies\":5")
                .contains("\"needs\":[\"+0.15 CGPA\",\"1 fewer backlog\"]").contains("\"summary\":\"Needs 1 fewer backlog\"");
        assertThat(get("/api/what-if?rollNo=CU2520&cgpaIncrease=0.15&backlogsCleared=1"))
                .contains("\"alreadyEligible\":[\"Bluepeak Systems\"]")
                .contains("\"newlyUnlocked\":[\"Acme Technologies\",\"Cedar Analytics\"]")
                .contains("\"stillBlocked\":[\"Delta Robotics\",\"Evergreen Infra\"]")
                .contains("\"cohortUnlocks\":{\"Acme Technologies\":");
        assertThat(get("/api/students?search=tara")).contains("\"cgpa\":7.85,\"activeBacklogs\":1");
        get("/api/what-if?rollNo=CU2520&cgpaIncrease=-1");
        assertThat(status).isEqualTo(400);
        assertThat(body).contains("Improvements must not be negative");
    }

    @Test
    void aGeneratedDriveHoldsEveryInvariantAndSavesNothing() throws Exception {
        assertThat(post("/api/drive/generated", "students", "60", "companies", "3", "seats", "4", "recruiters", "4",
                "seed", "42")).contains("\"violations\":[]").contains("\"recruiters\":4")
                .contains("\"persistence\":\"Generated data: results are shown but not saved\"");
        assertThat(status).isEqualTo(200);
        assertThat(get("/api/overview")).contains("\"applications\":0");
        assertThat(post("/api/drive/generated", "recruiters", "99")).contains("recruiters must be between 1 and 64");
    }

    @Test
    void aDriveOnStoredDataNeedsDataAndThenSavesItsResults() throws Exception {
        post("/api/drive/stored", "recruiters", "4", "seed", "7");
        assertThat(status).isEqualTo(400);
        assertThat(body).contains("Add at least one student and one company first");
        loadSampleData();
        assertThat(post("/api/drive/stored", "recruiters", "4", "seed", "7")).contains("\"violations\":[]")
                .contains("Results saved");
        assertThat(get("/api/overview")).doesNotContain("\"applications\":0,");
        assertThat(get("/api/report?name=overall")).contains("[\"Total students\",\"50\"]");
    }

    @Test
    void theLockNeverOversellsAndTheLifecycleShowsSixStates() throws Exception {
        assertThat(post("/api/drive/race", "threads", "8", "seats", "2", "window", "2")).contains("\"totalSeats\":6")
                .contains("\"safeGranted\":6,\"safeOversold\":0");
        assertThat(post("/api/drive/lifecycle")).containsSubsequence("\"NEW\"", "\"RUNNABLE\"", "\"BLOCKED\"",
                "\"WAITING\"", "\"TIMED_WAITING\"", "\"TERMINATED\"");
    }

    @Test
    void reportsAreShownAndExportedIntoTheDataFolder() throws Exception {
        loadSampleData();
        assertThat(get("/api/report?name=branch")).contains("\"title\":\"Branch-wise summary\"").contains("[\"CSE\",\"17\"");
        assertThat(get("/api/report?name=ranked&companyId=2")).contains("Ranked eligible students - Bluepeak Systems")
                .contains("[\"1\",\"CU2501\",\"Aarav Sharma\"");
        assertThat(get("/api/report?name=eligible&companyId=2")).contains("Eligible students - Bluepeak Systems");
        get("/api/report?name=nonsense");
        assertThat(status).isEqualTo(400);
        assertThat(post("/api/export", "what", "reports")).contains("Wrote 24 files");
        assertThat(tmp.resolve("data").resolve("reports").resolve("overall-summary.csv")).exists();
        assertThat(post("/api/export", "what", "students")).contains("\"message\":\"Wrote 1 file\"").contains("students-export.csv");
        assertThat(tmp.resolve("data").resolve("students-export.csv")).content().contains("CU2501");
        assertThat(post("/api/export", "what", "companies")).contains("companies-export.csv");
        assertThat(post("/api/export", "what", "audit")).contains("audit-backup.log");
        post("/api/export", "what", "everything");
        assertThat(status).isEqualTo(400);
    }

    @Test
    void aFileWithMistakesImportsTheGoodRowsAndListsTheRest() throws Exception {
        assertThat(post("/api/import/sample", "sample", "students-with-errors"))
                .contains("\"dataRows\":13,\"imported\":3,\"rejected\":10")
                .contains("[\"3\",\"expected 7 columns but found 5\",\"CU2602,Wrong Column Count,CSE,6,8.10\"]")
                .contains("CGPA 'eight' is not a number");
        assertThat(status).isEqualTo(200);
        assertThat(tmp.resolve("data").resolve("rejects.csv")).exists();
        post("/api/import/sample", "sample", "passwords");
        assertThat(status).isEqualTo(400);
    }

    @Test
    void anUploadedCsvIsImportedLikeAFile() throws Exception {
        String csv = "rollNo,name,branch,semester,cgpa,activeBacklogs,email\n"
                + "CU7001,\"Rao, Meena\",CSE,6,8.20,0,\n"
                + "CU7002,No Cgpa,CSE,6,,0,\n";
        assertThat(post("/api/import/upload", "type", "students", "csv", csv)).contains("\"dataRows\":2,\"imported\":1,\"rejected\":1");
        assertThat(get("/api/students")).contains("\"name\":\"Rao, Meena\"").doesNotContain("CU7002");
        post("/api/import/upload", "type", "passwords", "csv", csv);
        assertThat(status).isEqualTo(400);
    }
}
