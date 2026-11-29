package com.placewise;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.placewise.TestData.company;
import static com.placewise.TestData.student;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The same contract runs against BOTH storages, so they behave the same. Then each one's own tests. */
class StorageTest {

    private static final AtomicInteger DATABASE_NUMBER = new AtomicInteger();

    /** An H2 database in memory (MySQL mode) that counts the connections it hands out. */
    static class CountingDatabase extends DatabaseStorage {
        final AtomicInteger opened = new AtomicInteger();
        final AtomicInteger live = new AtomicInteger();
        private final String url;

        CountingDatabase() {
            this("jdbc:h2:mem:placewise" + DATABASE_NUMBER.incrementAndGet() + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        }

        private CountingDatabase(String url) {
            super(url, "sa", "");
            this.url = url;
            createTables();
        }

        String url() {
            return url;
        }

        @Override
        public Connection open() throws SQLException {
            Connection real = super.open();
            opened.incrementAndGet();
            live.incrementAndGet();
            boolean[] closed = {false};
            return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                    new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                        if ("close".equals(method.getName()) && !closed[0]) {
                            closed[0] = true;
                            live.decrementAndGet();
                        }
                        try {
                            return method.invoke(real, args);
                        } catch (InvocationTargetException e) {
                            throw e.getCause();
                        }
                    });
        }
    }

    /** All fields as text, because Student has no equals(). */
    static String text(Student s) {
        return s.getRollNo() + "|" + s.getName() + "|" + s.getBranch() + "|" + s.getSemester() + "|" + s.getCgpa()
                + "|" + s.getActiveBacklogs() + "|" + s.getEmail();
    }

    static String text(Company c) {
        return c.getId() + "|" + c.getName() + "|" + c.getMinCgpa() + "|" + c.getMaxBacklogs() + "|"
                + c.getAllowedBranches() + "|" + c.getPackageLpa() + "|" + c.getSeats();
    }

    private static List<String> rolls(List<Student> students) {
        List<String> rolls = new ArrayList<>();
        for (Student s : students) {
            rolls.add(s.getRollNo());
        }
        return rolls;
    }

    static Student asha() {
        return new Student("R1", "Asha Rao", "CSE", 4, new BigDecimal("8.25"), 1, "asha@uni.edu");
    }

    /** The tests both storages must pass. */
    abstract static class Contract {
        Storage storage;

        abstract Storage create();

        @BeforeEach
        void setUp() {
            storage = create();
        }

        @Test
        void studentsRoundTripEveryFieldAndMissingIsNull() {
            storage.addStudent(asha());
            assertThat(text(storage.findStudent("R1"))).isEqualTo(text(asha()));
            storage.addStudent(student("R2", "Bo", "IT", "7.00", 0));
            assertThat(storage.findStudent("R2").getEmail()).isNull();
            assertThat(storage.findStudent("NOPE")).isNull();
        }

        @Test
        void allStudentsAreSortedByRollNumber() {
            storage.addStudent(student("R3", "C", "CSE", "7", 0));
            storage.addStudent(student("R1", "A", "CSE", "7", 0));
            storage.addStudent(student("R2", "B", "CSE", "7", 0));
            assertThat(rolls(storage.allStudents())).containsExactly("R1", "R2", "R3");
        }

        @Test
        void aDuplicateRollNumberIsRefusedAndKeepsTheOriginal() {
            storage.addStudent(asha());
            assertThatThrownBy(() -> storage.addStudent(student("R1", "Impostor", "IT", "5", 9)))
                    .isInstanceOf(PlaceWiseException.class).hasMessage("Roll number already exists: R1");
            assertThat(text(storage.findStudent("R1"))).isEqualTo(text(asha()));
            assertThat(storage.allStudents()).hasSize(1);
        }

        @Test
        void updateAndDeleteReportMissingStudents() {
            storage.addStudent(asha());
            Student changed = new Student("R1", "Asha R.", "IT", 5, new BigDecimal("9.10"), 0, null);
            assertThat(storage.updateStudent(changed)).isTrue();
            assertThat(text(storage.findStudent("R1"))).isEqualTo(text(changed));
            assertThat(storage.updateStudent(student("MISSING", "7", 0))).isFalse();
            assertThat(storage.deleteStudent("R1")).isTrue();
            assertThat(storage.findStudent("R1")).isNull();
            assertThat(storage.deleteStudent("R1")).isFalse();
        }

        @Test
        void addStudentsIsAllOrNothing() {
            storage.addStudents(List.of());
            assertThat(storage.allStudents()).isEmpty();
            assertThatThrownBy(() -> storage.addStudents(List.of(student("R1", "7", 0), student("R2", "7", 0),
                    student("R1", "9", 0)))).hasMessage("Roll number already exists: R1");
            assertThat(storage.allStudents()).isEmpty();
            storage.addStudent(student("R5", "7", 0));
            assertThatThrownBy(() -> storage.addStudents(List.of(student("R1", "7", 0), student("R5", "9", 0),
                    student("R9", "8", 0)))).hasMessage("Roll number already exists: R5");
            assertThat(rolls(storage.allStudents())).containsExactly("R5");
            storage.addStudents(List.of(student("R1", "7", 0), student("R2", "8", 1), student("R3", "9", 2)));
            assertThat(storage.allStudents()).hasSize(4);
        }

        @Test
        void companiesGetIdsAndRoundTripBranches() {
            Company a = storage.addCompany(company("A", "6", 0, 1, "IT", "CSE"));
            Company b = storage.addCompany(company("B", "7", 0, 1));
            assertThat(a.getId()).isPositive().isLessThan(b.getId());
            assertThat(storage.findCompany(a.getId()).getAllowedBranches()).containsExactly("CSE", "IT");
            assertThat(storage.findCompany(b.getId()).getAllowedBranches()).isEmpty();
            assertThat(storage.allCompanies()).extracting(StorageTest::text).containsExactly(text(a), text(b));
            assertThat(storage.findCompany(999)).isNull();
        }

        @Test
        void updateReplacesFieldsAndBranchesAndReportsMissingCompanies() {
            Company saved = storage.addCompany(company("Acme", "7", 0, 2, "CSE", "IT"));
            Company changed = company(saved.getId(), "Acme Ltd", "8.25", 2, 9, "ECE");
            assertThat(storage.updateCompany(changed)).isTrue();
            assertThat(text(storage.findCompany(saved.getId()))).isEqualTo(text(changed));
            storage.updateCompany(company(saved.getId(), "Acme Ltd", "8.25", 2, 9));
            assertThat(storage.findCompany(saved.getId()).getAllowedBranches()).isEmpty();
            assertThat(storage.updateCompany(company(404, "Ghost", "7", 0, 1))).isFalse();
        }

        @Test
        void deleteRemovesTheCompany() {
            Company saved = storage.addCompany(company("Acme", "7", 0, 2, "CSE"));
            assertThat(storage.deleteCompany(saved.getId())).isTrue();
            assertThat(storage.findCompany(saved.getId())).isNull();
            assertThat(storage.deleteCompany(saved.getId())).isFalse();
            assertThat(storage.allCompanies()).isEmpty();
        }

        @Test
        void companyNamesAreUnique() {
            storage.addCompany(company("Acme", "7", 0, 1));
            assertThatThrownBy(() -> storage.addCompany(company("Acme", "8", 1, 2)))
                    .isInstanceOf(PlaceWiseException.class)
                    .hasMessage("Invalid company: Company name already exists: Acme")
                    .satisfies(e -> assertThat(((PlaceWiseException) e).getProblems())
                            .containsExactly("Company name already exists: Acme"));
            Company other = storage.addCompany(company("Beta", "7", 0, 1));
            assertThatThrownBy(() -> storage.updateCompany(company(other.getId(), "Acme", "7", 0, 1)))
                    .hasMessageContaining("already exists");
            assertThat(storage.findCompany(other.getId()).getName()).isEqualTo("Beta");
            assertThat(storage.allCompanies()).hasSize(2);
        }

        @Test
        void replaceApplicationsSwapsTheWholeContent() {
            storage.addStudent(student("R1", "8", 0));
            storage.addStudent(student("R2", "9", 0));
            Company acme = storage.addCompany(company("Acme", "7", 0, 2));
            storage.replaceApplications(List.of(new Application(storage.findStudent("R1"), acme)));
            Application other = new Application(storage.findStudent("R2"), acme, ApplicationStatus.WAITLISTED);
            storage.replaceApplications(List.of(other));
            List<Application> all = storage.allApplications();
            assertThat(all).hasSize(1);
            assertThat(all.get(0).getStudent().getRollNo()).isEqualTo("R2");
            assertThat(all.get(0).getStatus()).isEqualTo(ApplicationStatus.WAITLISTED);
        }
    }

    @Nested
    class Memory extends Contract {

        @Override
        Storage create() {
            return new MemoryStorage();
        }

        @Test
        void companyNamesIgnoreCapitals() { // (MySQL does too; H2 in the tests compares exactly)
            storage.addCompany(company("Acme", "7", 0, 1));
            assertThatThrownBy(() -> storage.addCompany(company("ACME", "8", 1, 2)))
                    .hasMessage("Invalid company: Company name already exists: ACME");
        }

        @Test
        void deletingAStudentKeepsItsApplicationsInMemoryMode() {
            storage.addStudent(student("R1", "8", 0));
            Company acme = storage.addCompany(company("Acme", "7", 0, 2));
            storage.replaceApplications(List.of(new Application(storage.findStudent("R1"), acme)));
            storage.deleteStudent("R1");
            assertThat(storage.allApplications()).hasSize(1); // (the database removes them: ON DELETE CASCADE)
            assertThat(storage.description()).isEqualTo("in-memory (data is lost on exit)");
        }
    }

    @Nested
    class Database extends Contract {

        private CountingDatabase db;

        @Override
        Storage create() {
            db = new CountingDatabase();
            return db;
        }

        @Test
        void sqlInjectionTextIsStoredLiterallyAndTheTableSurvives() {
            String evil = "Robert'); DROP TABLE students;--";
            Student s = new Student("X1' OR '1'='1", evil, "CSE", 3, new BigDecimal("7.00"), 0, null);
            storage.addStudent(s);
            assertThat(storage.findStudent("X1' OR '1'='1").getName()).isEqualTo(evil);
            assertThat(storage.findStudent("' OR '1'='1")).isNull();
            Company c = storage.addCompany(company("x'); DELETE FROM companies;--", "7", 0, 1));
            assertThat(storage.findCompany(c.getId()).getName()).isEqualTo("x'); DELETE FROM companies;--");
            assertThat(storage.allStudents()).hasSize(1);
            assertThat(storage.allCompanies()).hasSize(1);
            assertThat(storage.description()).isEqualTo("database");
        }

        @Test
        void aBadRowRollsTheWholeBatchBack() {
            Student bad = new Student("R2", "Bad", "CSE", 3, new BigDecimal("11.00"), 0, null); // CHECK fails
            assertThatThrownBy(() -> storage.addStudents(List.of(student("R1", "7", 0), bad)))
                    .isInstanceOf(PlaceWiseException.class).hasMessageStartingWith("Transaction rolled back: ");
            assertThat(storage.allStudents()).isEmpty();
        }

        @Test
        void noConnectionIsLeakedByAnyOperationSuccessfulOrFailing() {
            storage.addStudent(student("R1", "7", 0));
            storage.findStudent("R1");
            storage.allStudents();
            storage.updateStudent(student("R1", "8", 0));
            assertThatThrownBy(() -> storage.addStudent(student("R1", "7", 0)));
            assertThatThrownBy(() -> storage.addStudents(List.of(student("R1", "7", 0))));
            assertThatThrownBy(() -> storage.addStudents(List.of(new Student("R7", "x", "CSE", 3,
                    new BigDecimal("12.00"), 0, null))));
            Company acme = storage.addCompany(company("Acme", "7", 0, 2, "CSE"));
            storage.updateCompany(acme);
            storage.allCompanies();
            storage.allApplications();
            storage.deleteStudent("R1");
            storage.deleteCompany(acme.getId());
            assertThat(db.opened.get()).isGreaterThan(10);
            assertThat(db.live.get()).as("connections opened but never closed").isZero();
        }

        @Test
        void deletingAStudentOrCompanyCascadesToApplicationsAndBranches() throws SQLException {
            storage.addStudent(student("R1", "8", 0));
            storage.addStudent(student("R2", "9", 0));
            Company acme = storage.addCompany(company("Acme", "7", 0, 2, "CSE", "IT"));
            storage.replaceApplications(List.of(new Application(storage.findStudent("R1"), acme),
                    new Application(storage.findStudent("R2"), acme)));
            storage.deleteStudent("R1");
            assertThat(storage.allApplications()).extracting(a -> a.getStudent().getRollNo()).containsExactly("R2");
            storage.deleteCompany(acme.getId());
            assertThat(storage.allApplications()).isEmpty();
            try (Connection c = db.open();
                 PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM company_branches");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                assertThat(rs.getInt(1)).isZero();
            }
            assertThat(db.live.get()).isZero();
        }

        @Test
        void replaceApplicationsIsAllOrNothing() {
            storage.addStudent(student("R1", "8", 0));
            storage.addStudent(student("R2", "9", 0));
            Company acme = storage.addCompany(company("Acme", "7", 0, 2));
            storage.replaceApplications(List.of(new Application(storage.findStudent("R1"), acme)));
            Application ok = new Application(storage.findStudent("R2"), acme, ApplicationStatus.SELECTED);
            Application ghost = new Application(student("GHOST", "8", 0), acme); // no such student: foreign key fails
            assertThatThrownBy(() -> storage.replaceApplications(List.of(ok, ghost)))
                    .hasMessageStartingWith("Transaction rolled back: ");
            assertThat(storage.allApplications()).extracting(a -> a.getStudent().getRollNo()).containsExactly("R1");
        }

        @Test
        void manyRowsInOneBatch() {
            List<Student> many = new ArrayList<>();
            for (int i = 0; i < 2_000; i++) {
                many.add(student(String.format("B%05d", i), "7.5" + (i % 10), i % 3));
            }
            storage.addStudents(many);
            assertThat(storage.allStudents()).hasSize(2_000);
        }
    }

    // ------------------------------------------------------------------ settings and schema

    @TempDir
    Path tmp;

    @Test
    void settingsAreReadFromAPropertiesFileAndThePasswordIsHidden() throws IOException {
        Path file = tmp.resolve("db.properties");
        Files.writeString(file, "db.url=jdbc:h2:mem:x\ndb.user= sa \ndb.password=s3cret\n");
        DatabaseStorage db = DatabaseStorage.load(file);
        assertThat(db.toString()).isEqualTo("DbConfig[url=jdbc:h2:mem:x, user=sa, password=***]");
        assertThat(new DatabaseStorage("jdbc:x", "bob", "hunter2").toString()).contains("bob").doesNotContain("hunter2");
    }

    @Test
    void missingFileAndMissingUrlAreReportedClearly() throws IOException {
        assertThatThrownBy(() -> DatabaseStorage.load(tmp.resolve("absent.properties")))
                .isInstanceOf(PlaceWiseException.class).hasMessageContaining("Cannot read database settings from")
                .hasMessageContaining("absent.properties");
        Path noUrl = tmp.resolve("empty.properties");
        Files.writeString(noUrl, "db.user=sa\n");
        assertThatThrownBy(() -> DatabaseStorage.load(noUrl)).hasMessage("db.url is missing in the database settings");
    }

    @Test
    void schemaHasFourCreateStatementsAndRunsTwiceWithoutError() {
        List<String> statements = DatabaseStorage.schemaStatements();
        assertThat(statements).hasSize(4).allSatisfy(s -> assertThat(s).startsWith("CREATE TABLE IF NOT EXISTS"));
        assertThat(statements).noneMatch(s -> s.endsWith(";") || s.contains("--"));
        CountingDatabase db = new CountingDatabase(); // already ran once
        db.createTables();                            // a second run is harmless
        assertThat(db.live.get()).isZero();
    }

    @Test
    void aSchemaFailureIsReportedClearly() {
        DatabaseStorage broken = new DatabaseStorage("jdbc:none", "", "") {
            @Override
            public Connection open() throws SQLException {
                throw new SQLException("no database today");
            }
        };
        assertThatThrownBy(broken::createTables).isInstanceOf(PlaceWiseException.class)
                .hasMessage("Could not create the database schema: no database today");
    }

    @Test
    void theDatabaseRefusesNewConnectionsAfterClose() throws Exception {
        CountingDatabase h2 = new CountingDatabase();
        DatabaseStorage database = new DatabaseStorage(h2.url(), "sa", "");
        database.verify();
        try (Connection c = database.open()) {
            assertThat(c.isValid(1)).isTrue();
        }
        database.close();
        database.close(); // closing twice is fine
        assertThatThrownBy(database::open).isInstanceOf(PlaceWiseException.class).hasMessage("The database has been closed");
        assertThat(DriverManager.getConnection(h2.url(), "sa", "")).isNotNull();
    }

    @Test
    void verifyReportsUnreachableDatabasesClearlyWithoutThePassword() {
        DatabaseStorage database = new DatabaseStorage("jdbc:h2:tcp://localhost:1/nothing", "sa", "pw");
        assertThatThrownBy(database::verify).isInstanceOf(PlaceWiseException.class)
                .hasMessageStartingWith("Cannot connect to the database (DbConfig[url=jdbc:h2:tcp://localhost:1/nothing, "
                        + "user=sa, password=***]): ")
                .hasMessageNotContaining("=pw");
    }
}
