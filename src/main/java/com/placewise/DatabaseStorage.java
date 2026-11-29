package com.placewise;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * Keeps everything in MySQL with plain JDBC.
 * - Only PreparedStatement with ? placeholders: user text is never pasted into SQL.
 * - Every connection, statement and result set is closed by try-with-resources.
 * - Work that must happen completely or not at all runs in a transaction (commit / rollback).
 * The same SQL also runs on H2 in MySQL mode, which the tests use.
 */
public class DatabaseStorage implements Storage {

    private static final String STUDENT_COLUMNS = "roll_no, name, branch, semester, cgpa, active_backlogs, email";
    private static final String INSERT_STUDENT = "INSERT INTO students (" + STUDENT_COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String COMPANY_COLUMNS = "id, name, min_cgpa, max_backlogs, package_lpa, seats";
    private static final String INSERT_APPLICATION =
            "INSERT INTO applications (roll_no, company_id, status) VALUES (?, ?, ?)";

    private final String url;
    private final String user;
    private final String password;
    private volatile boolean closed = false;

    public DatabaseStorage(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    /** Reads db.url, db.user and db.password from a properties file. */
    public static DatabaseStorage load(Path file) {
        Properties properties = new Properties();
        try (FileReader reader = new FileReader(file.toFile(), StandardCharsets.UTF_8)) {
            properties.load(reader);
        } catch (IOException e) {
            throw new PlaceWiseException("Cannot read database settings from " + file + ": " + e.getMessage(), e);
        }
        String url = properties.getProperty("db.url", "").trim();
        if (url.isEmpty()) {
            throw new PlaceWiseException("db.url is missing in the database settings");
        }
        return new DatabaseStorage(url, properties.getProperty("db.user", "").trim(),
                properties.getProperty("db.password", ""));
    }

    /** The settings, with the password hidden so it never appears in a message. */
    @Override
    public String toString() {
        return "DbConfig[url=" + url + ", user=" + user + ", password=***]";
    }

    @Override
    public String description() {
        return "database";
    }

    public Connection open() throws SQLException {
        if (closed) {
            throw new PlaceWiseException("The database has been closed");
        }
        return DriverManager.getConnection(url, user, password);
    }

    /** Opens one connection now, so wrong settings fail at start-up and not in the middle of a menu. */
    public void verify() {
        try {
            open().close();
        } catch (SQLException e) {
            throw new PlaceWiseException("Cannot connect to the database (" + this + "): " + e.getMessage(), e);
        }
    }

    /** Runs schema.sql, so the tables exist the first time the program starts. */
    public void createTables() {
        List<String> statements = schemaStatements();
        try (Connection connection = open()) {
            for (String sql : statements) {
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    statement.execute();
                }
            }
        } catch (SQLException e) {
            throw new PlaceWiseException("Could not create the database schema: " + e.getMessage(), e);
        }
    }

    /** Splits schema.sql at every line that ends with a semicolon. Comment lines (--) are skipped. */
    static List<String> schemaStatements() {
        List<String> statements = new ArrayList<>();
        try (InputStream in = DatabaseStorage.class.getResourceAsStream("/schema.sql")) {
            if (in == null) {
                throw new PlaceWiseException("schema.sql is missing from the application");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            StringBuilder current = new StringBuilder();
            String line = reader.readLine();
            while (line != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !trimmed.startsWith("--")) {
                    current.append(line).append('\n');
                    if (trimmed.endsWith(";")) {
                        String sql = current.toString().trim();
                        statements.add(sql.substring(0, sql.length() - 1));
                        current.setLength(0);
                    }
                }
                line = reader.readLine();
            }
        } catch (IOException e) {
            throw new PlaceWiseException("Could not read schema.sql", e);
        }
        return statements;
    }

    @Override
    public void close() {
        closed = true;
    }

    // ------------------------------------------------------------------ students

    @Override
    public List<Student> allStudents() {
        String sql = "SELECT " + STUDENT_COLUMNS + " FROM students ORDER BY roll_no";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            List<Student> students = new ArrayList<>();
            while (rs.next()) {
                students.add(readStudent(rs));
            }
            return students;
        } catch (SQLException e) {
            throw failure("Could not read students", e);
        }
    }

    @Override
    public Student findStudent(String rollNo) {
        String sql = "SELECT " + STUDENT_COLUMNS + " FROM students WHERE roll_no = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, rollNo);
            try (ResultSet rs = statement.executeQuery()) {
                if (rs.next()) {
                    return readStudent(rs);
                }
                return null;
            }
        } catch (SQLException e) {
            throw failure("Could not read student " + rollNo, e);
        }
    }

    @Override
    public void addStudent(Student student) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(INSERT_STUDENT)) {
            fillStudent(statement, student);
            statement.executeUpdate();
        } catch (SQLException e) {
            if (isDuplicateKey(e)) {
                throw new PlaceWiseException("Roll number already exists: " + student.getRollNo(), e);
            }
            throw failure("Could not save student " + student.getRollNo(), e);
        }
    }

    @Override
    public void addStudents(List<Student> students) {
        Set<String> seen = new HashSet<>();
        for (Student student : students) {
            if (!seen.add(student.getRollNo())) { // add() returns false when the roll number was already there
                throw new PlaceWiseException("Roll number already exists: " + student.getRollNo());
            }
        }
        try (Connection connection = open()) {
            connection.setAutoCommit(false);           // start the transaction
            try (PreparedStatement statement = connection.prepareStatement(INSERT_STUDENT)) {
                for (Student student : students) {
                    fillStudent(statement, student);
                    statement.addBatch();
                }
                statement.executeBatch();
                connection.commit();                   // everything worked: make it permanent
            } catch (SQLException e) {
                rollback(connection, e);               // something failed: undo every row
                throw e;
            } finally {
                endTransaction(connection);
            }
        } catch (SQLException e) {
            if (isDuplicateKey(e)) {
                throw new PlaceWiseException("Roll number already exists: " + firstStoredRoll(students), e);
            }
            throw failure("Transaction rolled back", e);
        }
    }

    private String firstStoredRoll(List<Student> students) {
        for (Student student : students) {
            if (findStudent(student.getRollNo()) != null) {
                return student.getRollNo();
            }
        }
        return "(unknown)";
    }

    @Override
    public boolean updateStudent(Student student) {
        String sql = "UPDATE students SET name = ?, branch = ?, semester = ?, cgpa = ?, active_backlogs = ?, "
                + "email = ? WHERE roll_no = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, student.getName());
            statement.setString(2, student.getBranch());
            statement.setInt(3, student.getSemester());
            statement.setBigDecimal(4, student.getCgpa());
            statement.setInt(5, student.getActiveBacklogs());
            setEmail(statement, 6, student.getEmail());
            statement.setString(7, student.getRollNo());
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw failure("Could not update student " + student.getRollNo(), e);
        }
    }

    @Override
    public boolean deleteStudent(String rollNo) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM students WHERE roll_no = ?")) {
            statement.setString(1, rollNo);
            return statement.executeUpdate() > 0;   // ON DELETE CASCADE also removes the applications
        } catch (SQLException e) {
            throw failure("Could not delete student " + rollNo, e);
        }
    }

    private static Student readStudent(ResultSet rs) throws SQLException {
        return new Student(rs.getString("roll_no"), rs.getString("name"), rs.getString("branch"),
                rs.getInt("semester"), rs.getBigDecimal("cgpa"), rs.getInt("active_backlogs"), rs.getString("email"));
    }

    private static void fillStudent(PreparedStatement statement, Student student) throws SQLException {
        statement.setString(1, student.getRollNo());
        statement.setString(2, student.getName());
        statement.setString(3, student.getBranch());
        statement.setInt(4, student.getSemester());
        statement.setBigDecimal(5, student.getCgpa());
        statement.setInt(6, student.getActiveBacklogs());
        setEmail(statement, 7, student.getEmail());
    }

    private static void setEmail(PreparedStatement statement, int index, String email) throws SQLException {
        if (email == null) {
            statement.setNull(index, Types.VARCHAR);
        } else {
            statement.setString(index, email);
        }
    }

    // ------------------------------------------------------------------ companies

    @Override
    public List<Company> allCompanies() {
        try (Connection connection = open()) {
            // query 1: the companies; query 2: every branch row at once (not one query per company)
            List<Company> rows = new ArrayList<>();
            try (PreparedStatement statement =
                         connection.prepareStatement("SELECT " + COMPANY_COLUMNS + " FROM companies ORDER BY id");
                 ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    rows.add(readCompany(rs, new TreeSet<>()));
                }
            }
            Map<Long, Set<String>> branchesByCompany = new HashMap<>();
            try (PreparedStatement statement =
                         connection.prepareStatement("SELECT company_id, branch FROM company_branches");
                 ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    long companyId = rs.getLong("company_id");
                    Set<String> branches = branchesByCompany.get(companyId);
                    if (branches == null) {
                        branches = new TreeSet<>();
                        branchesByCompany.put(companyId, branches);
                    }
                    branches.add(rs.getString("branch"));
                }
            }
            List<Company> companies = new ArrayList<>();
            for (Company row : rows) {
                companies.add(withBranches(row, branchesByCompany.get(row.getId()))); // null means no rows: all branches
            }
            return companies;
        } catch (SQLException e) {
            throw failure("Could not read companies", e);
        }
    }

    @Override
    public Company findCompany(long id) {
        String sql = "SELECT " + COMPANY_COLUMNS + " FROM companies WHERE id = ?";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, id);
            Company row;
            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                row = readCompany(rs, new TreeSet<>());
            }
            return withBranches(row, readBranches(connection, id));
        } catch (SQLException e) {
            throw failure("Could not read company " + id, e);
        }
    }

    private static Set<String> readBranches(Connection connection, long companyId) throws SQLException {
        Set<String> branches = new TreeSet<>();
        try (PreparedStatement statement =
                     connection.prepareStatement("SELECT branch FROM company_branches WHERE company_id = ?")) {
            statement.setLong(1, companyId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    branches.add(rs.getString("branch"));
                }
            }
        }
        return branches;
    }

    @Override
    public Company addCompany(Company company) {
        String sql = "INSERT INTO companies (name, min_cgpa, max_backlogs, package_lpa, seats) VALUES (?, ?, ?, ?, ?)";
        try (Connection connection = open()) {
            connection.setAutoCommit(false);  // the company row and its branch rows are saved together
            try {
                long id;
                try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    fillCompany(statement, company);
                    statement.executeUpdate();
                    try (ResultSet keys = statement.getGeneratedKeys()) {
                        if (!keys.next()) {
                            throw new SQLException("The database returned no generated id");
                        }
                        id = keys.getLong(1);
                    }
                }
                insertBranches(connection, id, company.getAllowedBranches());
                connection.commit();
                return company.withId(id);
            } catch (SQLException e) {
                rollback(connection, e);
                throw e;
            } finally {
                endTransaction(connection);
            }
        } catch (SQLException e) {
            throw companyFailure(company, e);
        }
    }

    @Override
    public boolean updateCompany(Company company) {
        String sql = "UPDATE companies SET name = ?, min_cgpa = ?, max_backlogs = ?, package_lpa = ?, seats = ? "
                + "WHERE id = ?";
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                int changed;
                try (PreparedStatement statement = connection.prepareStatement(sql)) {
                    fillCompany(statement, company);
                    statement.setLong(6, company.getId());
                    changed = statement.executeUpdate();
                }
                if (changed == 0) {
                    connection.rollback();
                    return false; // no company with that id
                }
                try (PreparedStatement statement =
                             connection.prepareStatement("DELETE FROM company_branches WHERE company_id = ?")) {
                    statement.setLong(1, company.getId());       // replace the branch rows:
                    statement.executeUpdate();                   // old ones out ...
                }
                insertBranches(connection, company.getId(), company.getAllowedBranches()); // ... new ones in
                connection.commit();
                return true;
            } catch (SQLException e) {
                rollback(connection, e);
                throw e;
            } finally {
                endTransaction(connection);
            }
        } catch (SQLException e) {
            throw companyFailure(company, e);
        }
    }

    @Override
    public boolean deleteCompany(long id) {
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM companies WHERE id = ?")) {
            statement.setLong(1, id);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            throw failure("Could not delete company " + id, e);
        }
    }

    private static void insertBranches(Connection connection, long companyId, Set<String> branches)
            throws SQLException {
        if (branches.isEmpty()) {
            return; // no rows means "all branches allowed"
        }
        String sql = "INSERT INTO company_branches (company_id, branch) VALUES (?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (String branch : branches) {
                statement.setLong(1, companyId);
                statement.setString(2, branch);
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    private static Company withBranches(Company row, Set<String> branches) {
        return new Company(row.getId(), row.getName(), row.getMinCgpa(), row.getMaxBacklogs(), branches,
                row.getPackageLpa(), row.getSeats());
    }

    private static Company readCompany(ResultSet rs, Set<String> branches) throws SQLException {
        return new Company(rs.getLong("id"), rs.getString("name"), rs.getBigDecimal("min_cgpa"),
                rs.getInt("max_backlogs"), branches, rs.getBigDecimal("package_lpa"), rs.getInt("seats"));
    }

    private static void fillCompany(PreparedStatement statement, Company company) throws SQLException {
        statement.setString(1, company.getName());
        statement.setBigDecimal(2, company.getMinCgpa());
        statement.setInt(3, company.getMaxBacklogs());
        statement.setBigDecimal(4, company.getPackageLpa());
        statement.setInt(5, company.getSeats());
    }

    private static PlaceWiseException companyFailure(Company company, SQLException e) {
        if (isDuplicateKey(e)) {
            return Company.invalid(List.of("Company name already exists: " + company.getName()));
        }
        return failure("Could not save company " + company.getName(), e);
    }

    // ------------------------------------------------------------------ applications

    @Override
    public List<Application> allApplications() {
        Map<String, Student> studentsByRoll = new HashMap<>();
        for (Student student : allStudents()) {
            studentsByRoll.put(student.getRollNo(), student);
        }
        Map<Long, Company> companiesById = new HashMap<>();
        for (Company company : allCompanies()) {
            companiesById.put(company.getId(), company);
        }
        String sql = "SELECT roll_no, company_id, status FROM applications ORDER BY company_id, roll_no";
        try (Connection connection = open();
             PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet rs = statement.executeQuery()) {
            List<Application> applications = new ArrayList<>();
            while (rs.next()) {
                Student student = studentsByRoll.get(rs.getString("roll_no"));
                Company company = companiesById.get(rs.getLong("company_id"));
                ApplicationStatus status = ApplicationStatus.valueOf(rs.getString("status"));
                applications.add(new Application(student, company, status));
            }
            return applications;
        } catch (SQLException e) {
            throw failure("Could not read applications", e);
        }
    }

    @Override
    public void replaceApplications(List<Application> applications) {
        try (Connection connection = open()) {
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement statement = connection.prepareStatement("DELETE FROM applications")) {
                    statement.executeUpdate();
                }
                try (PreparedStatement statement = connection.prepareStatement(INSERT_APPLICATION)) {
                    for (Application application : applications) {
                        statement.setString(1, application.getStudent().getRollNo());
                        statement.setLong(2, application.getCompany().getId());
                        statement.setString(3, application.getStatus().name());
                        statement.addBatch();
                    }
                    statement.executeBatch();
                }
                connection.commit();
            } catch (SQLException e) {
                rollback(connection, e);
                throw e;
            } finally {
                endTransaction(connection);
            }
        } catch (SQLException e) {
            throw failure("Transaction rolled back", e);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static PlaceWiseException failure(String what, SQLException e) {
        return new PlaceWiseException(what + ": " + e.getMessage(), e);
    }

    private static void rollback(Connection connection, SQLException cause) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            cause.addSuppressed(rollbackFailure);
        }
    }

    /** Switches auto-commit back on. A failure here is ignored, so it never hides the real error. */
    private static void endTransaction(Connection connection) {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException ignored) {
            // the connection is closed right after this anyway
        }
    }

    /** True when the database refused a row because its key already exists (H2: 23505, MySQL: 1062). */
    static boolean isDuplicateKey(SQLException error) {
        Throwable t = error;
        while (t != null) {
            if (t instanceof SQLException) {
                SQLException e = (SQLException) t;
                while (e != null) {
                    boolean h2 = "23505".equals(e.getSQLState());
                    boolean mysql = "23000".equals(e.getSQLState()) && e.getErrorCode() == 1062;
                    if (h2 || mysql) {
                        return true;
                    }
                    e = e.getNextException();
                }
            }
            t = t.getCause();
        }
        return false;
    }
}
