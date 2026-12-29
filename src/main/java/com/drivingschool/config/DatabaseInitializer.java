package com.drivingschool.config;

import com.drivingschool.service.DrpcivExamSyncService;
import com.drivingschool.service.RouteGeneratorService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Seeds the database on first startup with BCrypt-hashed passwords,
 * sample driving school data, upcoming instructor availability slots,
 * and initial trainee reviews so the MVP works out of the box.
 */
@Component
public class DatabaseInitializer implements ApplicationRunner {

    private final JdbcTemplate jdbcTemplate;
    private final PasswordEncoder passwordEncoder;
    private final RouteGeneratorService routeGeneratorService;
    private final DrpcivExamSyncService drpcivExamSyncService;

    public DatabaseInitializer(JdbcTemplate jdbcTemplate,
                               PasswordEncoder passwordEncoder,
                               RouteGeneratorService routeGeneratorService,
                               DrpcivExamSyncService drpcivExamSyncService) {
        this.jdbcTemplate = jdbcTemplate;
        this.passwordEncoder = passwordEncoder;
        this.routeGeneratorService = routeGeneratorService;
        this.drpcivExamSyncService = drpcivExamSyncService;
    }

    @Override
    public void run(ApplicationArguments args) {
        ensureStatusCheckConstraintsUpToDate();
        seedBaseDataIfEmpty();
        ensurePasswordsAreBCryptHashed();
        seedAvailabilitySlotsIfEmpty();
        seedInstructorReviewsIfEmpty();
        seedTheoryQuestionsIfEmpty();
        seedAiHubDemoDataIfEmpty();
        seedBucharestRoutesIfEmpty();
        seedDrpcivExamSyncIfEmpty();
        seedPartnerClinicsIfEmpty();
        migrateSessionAndExamDatesToDec2026();
    }

    /**
     * Upgrades legacy H2 CHECK constraints on Exam.Status and Session.Status
     * so existing local database files allow the 'Cancelled' status without recreating the DB.
     */
    private void ensureStatusCheckConstraintsUpToDate() {
        upgradeStatusConstraintIfMissingCancelled(
                "EXAM",
                "CHK_EXAM_STATUS",
                "ALTER TABLE Exam ADD CONSTRAINT CHK_EXAM_STATUS CHECK (Status IN ('Scheduled', 'Completed', 'Passed', 'Failed', 'Cancelled'))"
        );
        upgradeStatusConstraintIfMissingCancelled(
                "SESSION",
                "CHK_SESSION_STATUS",
                "ALTER TABLE Session ADD CONSTRAINT CHK_SESSION_STATUS CHECK (Status IN ('Scheduled', 'Completed', 'Cancelled'))"
        );
    }

    private void upgradeStatusConstraintIfMissingCancelled(String tableName, String newConstraintName, String addConstraintSql) {
        try {
            String query = """
                    SELECT tc.CONSTRAINT_NAME, cc.CHECK_CLAUSE
                    FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS tc
                    JOIN INFORMATION_SCHEMA.CHECK_CONSTRAINTS cc
                      ON tc.CONSTRAINT_SCHEMA = cc.CONSTRAINT_SCHEMA
                     AND tc.CONSTRAINT_NAME = cc.CONSTRAINT_NAME
                    WHERE UPPER(tc.TABLE_NAME) = ?
                      AND tc.CONSTRAINT_TYPE = 'CHECK'
                    """;
            List<Map<String, Object>> constraints = jdbcTemplate.queryForList(query, tableName.toUpperCase());
            boolean needsUpgrade = false;

            for (Map<String, Object> row : constraints) {
                String name = String.valueOf(row.get("CONSTRAINT_NAME"));
                String clause = String.valueOf(row.get("CHECK_CLAUSE")).toUpperCase();
                if (clause.contains("STATUS") && !clause.contains("CANCELLED")) {
                    jdbcTemplate.execute("ALTER TABLE " + tableName + " DROP CONSTRAINT \"" + name + "\"");
                    needsUpgrade = true;
                }
            }

            if (needsUpgrade) {
                jdbcTemplate.execute("ALTER TABLE " + tableName + " DROP CONSTRAINT IF EXISTS " + newConstraintName);
                jdbcTemplate.execute(addConstraintSql);
            }
        } catch (Exception ignored) {
            // Safe no-op if schema metadata differs
        }
    }

    private void seedBaseDataIfEmpty() {
        Integer userCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM AppUser", Integer.class);
        if (userCount != null && userCount > 0) {
            return;
        }

        String encodedPassword = passwordEncoder.encode("password123");

        // 1. AppUser (1..15)
        String insertUserSql = "INSERT INTO AppUser (Username, Password, Email, Role, IsActive) VALUES (?, ?, ?, ?, TRUE)";
        Object[][] users = {
                {"admin", encodedPassword, "admin@drivingschool.com", "ADMIN"},
                {"admin2", encodedPassword, "admin2@drivingschool.com", "ADMIN"},
                {"popescu.marian", encodedPassword, "marian.popescu@drivingschool.com", "INSTRUCTOR"},
                {"ionescu.alex", encodedPassword, "alex.ionescu@drivingschool.com", "INSTRUCTOR"},
                {"stanciu.vasile", encodedPassword, "vasile.stanciu@drivingschool.com", "INSTRUCTOR"},
                {"mihai.victor", encodedPassword, "victor.mihai@drivingschool.com", "INSTRUCTOR"},
                {"dragan.ionel", encodedPassword, "ionel.dragan@drivingschool.com", "INSTRUCTOR"},
                {"stanciu.andreea", encodedPassword, "andreea.stanciu@email.com", "TRAINEE"},
                {"mosu.alexia", encodedPassword, "alexia.mosu@email.com", "TRAINEE"},
                {"predescu.ionut", encodedPassword, "ionut.predescu@email.com", "TRAINEE"},
                {"ionescu.maria", encodedPassword, "maria.ionescu@email.com", "TRAINEE"},
                {"popa.andrei", encodedPassword, "andrei.popa@email.com", "TRAINEE"},
                {"georgescu.elena", encodedPassword, "elena.georgescu@email.com", "TRAINEE"},
                {"dumitrescu.vlad", encodedPassword, "vlad.dumitrescu@email.com", "TRAINEE"},
                {"stan.ioana", encodedPassword, "ioana.stan@email.com", "TRAINEE"}
        };
        for (Object[] u : users) {
            jdbcTemplate.update(insertUserSql, u);
        }

        // 2. Administrators
        jdbcTemplate.update("INSERT INTO Administrator (UserID, FirstName, LastName, Phone) VALUES (1, 'Mihai', 'Popescu', '0721234567')");
        jdbcTemplate.update("INSERT INTO Administrator (UserID, FirstName, LastName, Phone) VALUES (2, 'Ana', 'Ionescu', '0732345678')");

        // 3. Instructors (IDs 1..5)
        jdbcTemplate.update("INSERT INTO Instructor (UserID, FirstName, LastName, Phone, HireDate) VALUES (3, 'Marian', 'Popescu', '0765865248', '2015-01-03')");
        jdbcTemplate.update("INSERT INTO Instructor (UserID, FirstName, LastName, Phone, HireDate) VALUES (4, 'Alexandru', 'Ionescu', '0751256872', '2015-01-03')");
        jdbcTemplate.update("INSERT INTO Instructor (UserID, FirstName, LastName, Phone, HireDate) VALUES (5, 'Vasile', 'Stanciu', '0757090125', '2015-01-03')");
        jdbcTemplate.update("INSERT INTO Instructor (UserID, FirstName, LastName, Phone, HireDate) VALUES (6, 'Victor', 'Mihai', '0762458961', '2016-02-05')");
        jdbcTemplate.update("INSERT INTO Instructor (UserID, FirstName, LastName, Phone, HireDate) VALUES (7, 'Ionel', 'Dragan', '0728445669', '2017-01-23')");

        // 4. Trainees (IDs 1..8 — all enrolled in 2026)
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (8, 'Andreea', 'Stanciu', '6040521430057', 'Strada 1907, 122', '0762387062', '2026-08-20', 'B', 'Active', 3)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (9, 'Alexia', 'Mosu', '6041025485596', 'Strada Dunarii, 115', '0768123554', '2026-10-12', 'B', 'Active', 5)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (10, 'Ionut', 'Predescu', '5000630786459', 'Mihai Bravu, 200', '0794125684', '2026-02-13', 'A', 'Completed', 1)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (11, 'Maria', 'Ionescu', '6020512345678', 'Str. Libertatii, 12', '0723344556', '2026-03-05', 'B', 'Completed', 2)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (12, 'Andrei', 'Popa', '5011212345678', 'Bd. Unirii, 45', '0734455667', '2026-01-20', 'A', 'Completed', 1)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (13, 'Elena', 'Georgescu', '6020709876543', 'Str. Mihai Eminescu, 9', '0745566778', '2026-09-28', 'B', 'Active', 3)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (14, 'Vlad', 'Dumitrescu', '5010312345678', 'Str. Victoriei, 7', '0756677889', '2026-02-13', 'C', 'Completed', 4)");
        jdbcTemplate.update("INSERT INTO Trainee (UserID, FirstName, LastName, SSN, Address, Phone, EnrollmentDate, LicenseCategory, Status, AssignedInstructorID) VALUES (15, 'Ioana', 'Stan', '6020812345678', 'Str. Carol, 21', '0767788990', '2026-11-01', 'A1', 'Active', 2)");

        // 5. Cars
        jdbcTemplate.update("INSERT INTO Car (LicensePlate, Brand, Model, TransmissionType, AssignedInstructorID) VALUES ('B-12-ABC', 'Dacia', 'Logan', 'Manual', 1)");
        jdbcTemplate.update("INSERT INTO Car (LicensePlate, Brand, Model, TransmissionType, AssignedInstructorID) VALUES ('CJ-345-XYZ', 'Renault', 'Clio', 'Automatic', 2)");
        jdbcTemplate.update("INSERT INTO Car (LicensePlate, Brand, Model, TransmissionType, AssignedInstructorID) VALUES ('IF-78-DEF', 'Volkswagen', 'Golf', 'Manual', 3)");
        jdbcTemplate.update("INSERT INTO Car (LicensePlate, Brand, Model, TransmissionType, AssignedInstructorID) VALUES ('TM-90-GHA', 'Ford', 'Focus', 'Automatic', 4)");
        jdbcTemplate.update("INSERT INTO Car (LicensePlate, Brand, Model, TransmissionType, AssignedInstructorID) VALUES ('AR-23-JKL', 'Opel', 'Corsa', 'Manual', 5)");

        // 6. Payments
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (3200.00, '2025-08-21', 'Card', 'Full payment', 1)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (2000.00, '2025-10-12', 'Cash', 'First installment', 2)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (1000.00, '2024-02-13', 'Card', 'First installment', 3)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (1800.00, '2024-07-01', 'Card', 'Second installment', 3)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (3000.00, '2024-03-06', 'Cash', 'Full payment', 4)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (1000.00, '2024-01-20', 'Cash', 'First installment', 5)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (1200.00, '2024-08-12', 'Card', 'Second installment', 5)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (3120.00, '2025-02-27', 'Cash', 'Full payment', 6)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (1500.00, '2024-02-13', 'Card', 'First installment', 7)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (1800.00, '2024-10-01', 'Cash', 'Second installment', 7)");
        jdbcTemplate.update("INSERT INTO Payment (Amount, PaymentDate, PaymentMethod, Details, TraineeID) VALUES (900.00, '2025-04-01', 'Card', 'First installment', 8)");

        // 7. Exams (starting December 2026, with upcoming exams into January 2027)
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-30', 'Scheduled', 1)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2027-01-08', 'Scheduled', 2)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-04', 'Completed', 3)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Practical', '2026-12-14', 'Completed', 3)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-05', 'Completed', 4)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Practical', '2026-12-16', 'Completed', 4)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-07', 'Completed', 5)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Practical', '2026-12-18', 'Completed', 5)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-10', 'Completed', 6)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Practical', '2027-01-14', 'Scheduled', 6)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-08', 'Completed', 7)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Practical', '2026-12-21', 'Completed', 7)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Theoretical', '2026-12-12', 'Completed', 8)");
        jdbcTemplate.update("INSERT INTO Exam (ExamType, ScheduledDate, Status, TraineeID) VALUES ('Practical', '2027-01-20', 'Scheduled', 8)");

        // 8. Sessions (1..12 — completed in December 2026, upcoming in late Dec 2026 & Jan 2027)
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-15 09:00:00', '2026-12-15 10:30:00', 'Completed', 'Good progress with clutch control and city turns.', 3, 1)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-16 11:00:00', '2026-12-16 12:30:00', 'Completed', NULL, 5, 2)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-04 14:00:00', '2026-12-04 15:30:00', 'Completed', 'Very attentive', 1, 3)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-06 10:00:00', '2026-12-06 11:30:00', 'Completed', 'Progressed well', 2, 4)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-08 09:30:00', '2026-12-08 11:00:00', 'Completed', NULL, 1, 5)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-30 10:00:00', '2026-12-30 11:30:00', 'Scheduled', NULL, 3, 6)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-10 08:30:00', '2026-12-10 10:00:00', 'Completed', 'Excellent', 4, 7)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Practical', '2026-12-18 14:00:00', '2026-12-18 15:30:00', 'Completed', NULL, 2, 8)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Theoretical', '2027-01-05 09:00:00', '2027-01-05 11:00:00', 'Scheduled', NULL, 1, NULL)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Theoretical', '2026-12-19 14:00:00', '2026-12-19 16:00:00', 'Completed', 'All trainees understood the lesson', 2, NULL)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Theoretical', '2026-12-11 10:00:00', '2026-12-11 12:00:00', 'Completed', NULL, 3, NULL)");
        jdbcTemplate.update("INSERT INTO Session (SessionType, StartDateTime, EndDateTime, Status, InstructorFeedback, InstructorID, TraineeID) VALUES ('Theoretical', '2027-01-08 14:00:00', '2027-01-08 16:00:00', 'Scheduled', NULL, 4, NULL)");

        // 9. Trainee_Session
        int[][] enrollments = {{1, 9}, {2, 9}, {6, 9}, {8, 9}, {1, 10}, {2, 10}, {3, 11}, {4, 11}, {5, 11}, {7, 11}, {6, 12}, {8, 12}};
        for (int[] e : enrollments) {
            jdbcTemplate.update("INSERT INTO Trainee_Session (TraineeID, SessionID) VALUES (?, ?)", e[0], e[1]);
        }
    }

    private void ensurePasswordsAreBCryptHashed() {
        List<Map<String, Object>> users = jdbcTemplate.queryForList("SELECT UserID, Password FROM AppUser");
        for (Map<String, Object> u : users) {
            String pwd = (String) u.get("PASSWORD");
            if (pwd != null && !pwd.startsWith("$2a$") && !pwd.startsWith("$2b$") && !pwd.startsWith("$2y$")) {
                Integer userId = ((Number) u.get("USERID")).intValue();
                jdbcTemplate.update("UPDATE AppUser SET Password = ? WHERE UserID = ?", passwordEncoder.encode(pwd), userId);
            }
        }
    }

    private void seedAvailabilitySlotsIfEmpty() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM InstructorAvailability", Integer.class);
        if (count != null && count > 0) {
            return;
        }

        List<Integer> instructorIds = jdbcTemplate.queryForList("SELECT InstructorID FROM Instructor ORDER BY InstructorID", Integer.class);
        LocalDate tomorrow = LocalDate.now().plusDays(1);

        String[] notes = {
                "City traffic & roundabouts",
                "Parallel & perpendicular parking practice",
                "Exam route simulation",
                "Highway & lane merging practice",
                "Defensive driving & intersections"
        };

        String sql = "INSERT INTO InstructorAvailability (InstructorID, StartDateTime, EndDateTime, IsBooked, Notes) VALUES (?, ?, ?, FALSE, ?)";

        for (int idx = 0; idx < instructorIds.size(); idx++) {
            Integer instructorId = instructorIds.get(idx);
            // Spread open slots across late Dec 2026 & early Jan 2027
            LocalDate day1 = tomorrow.plusDays(idx % 2);
            LocalDate day2 = tomorrow.plusDays(3 + (idx % 2));
            LocalDate day3 = tomorrow.plusDays(7 + (idx % 3));

            jdbcTemplate.update(sql, instructorId,
                    Timestamp.valueOf(LocalDateTime.of(day1, LocalTime.of(9, 0))),
                    Timestamp.valueOf(LocalDateTime.of(day1, LocalTime.of(10, 30))),
                    notes[idx % notes.length]);

            jdbcTemplate.update(sql, instructorId,
                    Timestamp.valueOf(LocalDateTime.of(day1, LocalTime.of(14, 0))),
                    Timestamp.valueOf(LocalDateTime.of(day1, LocalTime.of(15, 30))),
                    notes[(idx + 1) % notes.length]);

            jdbcTemplate.update(sql, instructorId,
                    Timestamp.valueOf(LocalDateTime.of(day2, LocalTime.of(11, 0))),
                    Timestamp.valueOf(LocalDateTime.of(day2, LocalTime.of(12, 30))),
                    notes[(idx + 2) % notes.length]);

            jdbcTemplate.update(sql, instructorId,
                    Timestamp.valueOf(LocalDateTime.of(day3, LocalTime.of(16, 0))),
                    Timestamp.valueOf(LocalDateTime.of(day3, LocalTime.of(17, 30))),
                    notes[(idx + 3) % notes.length]);
        }
    }

    private void seedInstructorReviewsIfEmpty() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM InstructorReview", Integer.class);
        if (count != null && count > 0) {
            return;
        }

        // Only seed if default instructors & trainees exist
        Integer instructorCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Instructor", Integer.class);
        Integer traineeCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Trainee", Integer.class);
        if (instructorCount == null || instructorCount < 5 || traineeCount == null || traineeCount < 8) {
            return;
        }

        String sql = "INSERT INTO InstructorReview (InstructorID, TraineeID, Rating, Comment) VALUES (?, ?, ?, ?)";
        // Instructor 1 (Marian Popescu) -> 5.0 avg (Top Rated)
        jdbcTemplate.update(sql, 1, 3, 5, "Very calm and structured lessons. Passed my exam on the first attempt!");
        jdbcTemplate.update(sql, 1, 5, 5, "Explains every intersection rule clearly and gives great practical tips.");

        // Instructor 2 (Alexandru Ionescu, Automatic) -> 4.5 avg (Top Rated)
        jdbcTemplate.update(sql, 2, 4, 5, "Best choice if you want to learn on an automatic car. Super patient!");
        jdbcTemplate.update(sql, 2, 8, 4, "Clear instructions and flexible schedule. Highly recommend.");

        // Instructor 3 (Vasile Stanciu) -> 5.0 avg (Top Rated)
        jdbcTemplate.update(sql, 3, 6, 5, "Great energy and lots of real exam-route practice. Built my confidence fast.");
        jdbcTemplate.update(sql, 3, 4, 5, "Very attentive to details like mirrors and parking maneuvers.");

        // Instructor 4 (Victor Mihai, Automatic) -> 4.0 avg
        jdbcTemplate.update(sql, 4, 7, 4, "Punctual and professional. Solid preparation for heavy traffic.");

        // Instructor 5 (Ionel Dragan) -> 4.0 avg
        jdbcTemplate.update(sql, 5, 2, 4, "Good feedback after each session and easy to communicate with.");
    }

    private void seedTheoryQuestionsIfEmpty() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM TheoryQuestion", Integer.class);
        if (count != null && count > 0) {
            return;
        }

        String sql = """
                INSERT INTO TheoryQuestion (Topic, Difficulty, QuestionText, OptionA, OptionB, OptionC, CorrectOption, Explanation)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        Object[][] questions = {
                // 1. Priority (Prioritate de trecere)
                {"Priority", "Easy",
                        "Who has right-of-way inside a roundabout (sens giratoriu) marked with the standard roundabout sign?",
                        "Vehicles entering the roundabout from the right",
                        "Vehicles already circulating inside the roundabout",
                        "Larger vehicles regardless of position",
                        "B",
                        "Under OUG 195/2002, vehicles already circulating inside a roundabout have priority over vehicles entering it."},
                {"Priority", "Medium",
                        "At an unmarked intersection of two equal roads, two cars arrive simultaneously. Which vehicle passes first?",
                        "The vehicle coming from the right (prioritate de dreapta)",
                        "The vehicle driving straight ahead regardless of direction",
                        "The vehicle that signals first",
                        "A",
                        "At unmarked intersections of equal-rank roads, the right-hand rule (prioritate de dreapta) applies."},
                {"Priority", "Hard",
                        "When approaching an intersection with a green traffic light and a police officer signaling you to stop, what must you obey?",
                        "The green traffic light",
                        "The traffic sign mounted under the light",
                        "The police officer's signal",
                        "C",
                        "Traffic hierarchy: police officer signals always override traffic lights, road signs, and general rules."},
                {"Priority", "Medium",
                        "A tram is moving straight inside an unmarked intersection while a car approaches from the tram's right. Who goes first?",
                        "The tram, unless turning left",
                        "The car coming from the right",
                        "Whichever vehicle enters the intersection first",
                        "A",
                        "In unmarked intersections, trams in motion have priority over other vehicles, except when the tram turns left."},

                // 2. Speed Limits (Limite de viteza)
                {"Speed Limits", "Easy",
                        "What is the maximum legal speed limit for Category B vehicles on a motorway (autostrada) in Romania?",
                        "110 km/h",
                        "120 km/h",
                        "130 km/h",
                        "C",
                        "For Category B, maximum speed is 130 km/h on motorways, 120 km/h on expressways, 100 km/h on European roads, 90 km/h on other roads outside cities, and 50 km/h inside cities."},
                {"Speed Limits", "Medium",
                        "By how much must a beginner driver (less than 1 year of experience) reduce the maximum speed limit outside localities?",
                        "10 km/h below the posted category limit",
                        "20 km/h below the category limit (outside localities)",
                        "30 km/h everywhere including inside cities",
                        "B",
                        "Beginner drivers (under 1 year of license) must drive at least 20 km/h below the maximum limit for their vehicle category outside localities."},
                {"Speed Limits", "Medium",
                        "What is the maximum speed allowed when driving past a railway level crossing without barriers?",
                        "You must stop completely to verify, regardless of visibility",
                        "30 km/h in localities and 50 km/h outside",
                        "50 km/h if no train is audible",
                        "A",
                        "At an unguarded level crossing without barriers or light signals, drivers are legally required to stop and make sure no train is approaching."},
                {"Speed Limits", "Hard",
                        "What is the maximum speed limit inside localities when approaching a pedestrian crossing with limited visibility?",
                        "30 km/h",
                        "40 km/h",
                        "50 km/h",
                        "A",
                        "Drivers must reduce speed to max 30 km/h in localities (50 km/h outside) at uncontrolled pedestrian crossings, schools, curves with poor visibility, or slippery roads."},

                // 3. Traffic Signs (Indicatoare si marcaje)
                {"Traffic Signs", "Easy",
                        "What shape is the STOP (Oprire) road sign so drivers can recognize it even from behind or in snow?",
                        "Equilateral triangle pointing down",
                        "Red octagon",
                        "Blue circle",
                        "B",
                        "The STOP sign has a unique octagonal shape so it is unmistakable from every angle; Yield (Cedeaza trecerea) is an inverted triangle."},
                {"Traffic Signs", "Easy",
                        "What does a continuous solid white longitudinal line between lanes indicate?",
                        "Crossing it is allowed only when overtaking slow tractors",
                        "Crossing or straddling the line is strictly prohibited",
                        "Parking is permitted next to the line",
                        "B",
                        "A continuous longitudinal line strictly prohibits crossing or straddling it with your vehicle."},
                {"Traffic Signs", "Medium",
                        "What does a flashing yellow traffic light at an intersection mean?",
                        "The intersection is closed to traffic",
                        "Proceed with caution and obey road signs or right-hand priority",
                        "Stop completely for 3 seconds before continuing",
                        "B",
                        "A flashing yellow light warns of a hazard and tells you to obey the posted priority signs (or right-hand rule if no signs exist)."},
                {"Traffic Signs", "Hard",
                        "Which combination of signs cancels all previous local speed and overtaking restrictions?",
                        "A white circular sign with diagonal black bars (Sfarsitul tuturor restrictiilor)",
                        "A blue square 'One Way' sign",
                        "A yellow diamond 'Priority Road' sign",
                        "A",
                        "The 'End of all restrictions' sign (white circle with black diagonal stripes) ends prior speed limit, no-overtaking, and horn restrictions."},

                // 4. Parking & Stopping (Oprire si stationare)
                {"Parking & Stopping", "Easy",
                        "What is the minimum distance from an intersection within which stopping and parking are prohibited?",
                        "10 meters",
                        "25 meters",
                        "50 meters",
                        "B",
                        "Stopping and parking are prohibited within 25 meters before and after intersections, including pedestrian crossings."},
                {"Parking & Stopping", "Medium",
                        "How long can a vehicle remain immobilized voluntarily before 'stopping' (oprire) legally becomes 'parking' (stationare)?",
                        "More than 2 minutes",
                        "More than 5 minutes",
                        "More than 15 minutes",
                        "B",
                        "Under Romanian traffic law, voluntary immobilization up to 5 minutes is stopping (oprire); over 5 minutes is parking (stationare)."},
                {"Parking & Stopping", "Medium",
                        "Is stopping permitted within 25 meters before or after a marked pedestrian crossing?",
                        "Yes, if hazard lights are turned on",
                        "Only for dropping off passengers",
                        "No, stopping is strictly forbidden within 25m before and after a crosswalk",
                        "C",
                        "Stopping near pedestrian crossings blocks visibility of pedestrians and is forbidden within 25 meters on either side."},
                {"Parking & Stopping", "Hard",
                        "When is parking allowed on a sidewalk (trotuar) in Romania?",
                        "Whenever at least 1 meter of space remains for pedestrians, even without signs",
                        "Only where explicitly permitted by road signs/markings AND leaving at least 1m for pedestrians",
                        "Anytime during nighttime hours (22:00 - 06:00)",
                        "B",
                        "Parking on the sidewalk is prohibited unless explicitly authorized by road signs/markings and at least 1 meter remains free for pedestrians."},

                // 5. Safety & First Aid (Conducere preventiva si prim ajutor)
                {"Safety & First Aid", "Easy",
                        "Which mandatory safety items must every passenger car carry in Romania?",
                        "Medical first-aid kit, 2 reflective triangles, and a valid fire extinguisher",
                        "Only a spare tire and reflective vest",
                        "First-aid kit and jumper cables",
                        "A",
                        "Cars must carry an approved first-aid kit, two reflective warning triangles, and a valid fire extinguisher."},
                {"Safety & First Aid", "Medium",
                        "In an accident with an unconscious injured person who is breathing normally, what is the recommended position?",
                        "Flat on their back with legs elevated",
                        "Recovery position (pozitia laterala de siguranta) if no spinal injury is suspected",
                        "Seated upright against the car door",
                        "B",
                        "The lateral recovery position keeps the airway open and prevents choking when no spinal trauma is suspected."},
                {"Safety & First Aid", "Medium",
                        "At what distance behind a broken-down vehicle outside localities should you place a reflective warning triangle?",
                        "At least 5 meters",
                        "At least 30 meters",
                        "At least 100 meters",
                        "B",
                        "Warning triangles must be placed at least 30 meters behind the vehicle (closer only in cities where visibility allows)."},
                {"Safety & First Aid", "Hard",
                        "What is the safest action if your vehicle starts aquaplaning on a wet road?",
                        "Brake sharply and turn the steering wheel hard toward the shoulder",
                        "Ease off the accelerator, hold the wheel steady, and avoid sudden braking",
                        "Shift immediately into neutral and pull the handbrake",
                        "B",
                        "During aquaplaning, easing off the accelerator without sudden steering or braking lets the tires regain traction smoothly."},

                // 6. Sanctions & Points (Sanctiuni si contraventii)
                {"Sanctions & Points", "Easy",
                        "How many penalty points (puncte de penalizare) accumulated within 6 months trigger a 30-day license suspension?",
                        "10 points",
                        "15 points",
                        "20 points",
                        "B",
                        "Accumulating 15 penalty points results in a 30-day suspension of the driving right."},
                {"Sanctions & Points", "Medium",
                        "What is the legal blood alcohol limit for drivers in Romania?",
                        "0.00 g/l (zero tolerance)",
                        "0.20 g/l for experienced drivers",
                        "0.50 g/l outside localities",
                        "A",
                        "Romania enforces strict zero tolerance (0.00) for alcohol while driving. Up to 0.80 g/l blood alcohol is a contravention with license suspension; above 0.80 g/l is a criminal offense."},
                {"Sanctions & Points", "Medium",
                        "Exceeding the legal speed limit by more than 50 km/h results in which sanction besides a fine?",
                        "A written warning only",
                        "License suspension for 90 days",
                        "Permanent license cancellation",
                        "B",
                        "Exceeding the speed limit by more than 50 km/h carries a 90-day license suspension (and 120 days if exceeded by more than 70 km/h)."},
                {"Sanctions & Points", "Hard",
                        "What is the minimum number of correct answers needed to pass the official Category B DRPCIV theoretical exam (26 questions)?",
                        "20 out of 26",
                        "22 out of 26",
                        "24 out of 26",
                        "B",
                        "To pass the Category B DRPCIV theoretical exam, you must answer at least 22 out of 26 questions correctly within 30 minutes (max 4 mistakes)."}
        };

        for (Object[] q : questions) {
            jdbcTemplate.update(sql, q);
        }
    }

    private void seedAiHubDemoDataIfEmpty() {
        Integer subCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM AiSubscription", Integer.class);
        if (subCount == null || subCount == 0) {
            Integer traineeCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Trainee", Integer.class);
            if (traineeCount != null && traineeCount >= 6) {
                // Seed Trainee 1 (stanciu.andreea) on FREE so she can try free Q&A and toggle AI Pro live in demo
                jdbcTemplate.update(
                        "INSERT INTO AiSubscription (TraineeID, PlanName, MonthlyFee, IsActive, ActivatedAt, FreeQuestionsUsed) VALUES (1, 'FREE', 0.00, FALSE, NULL, 0)");
                // Seed Trainees 2 & 6 on active AI_PRO so Admin Dashboard displays active AI MRR
                jdbcTemplate.update(
                        "INSERT INTO AiSubscription (TraineeID, PlanName, MonthlyFee, IsActive, ActivatedAt, FreeQuestionsUsed) VALUES (2, 'AI_PRO', 49.00, TRUE, CURRENT_TIMESTAMP, 0)");
                jdbcTemplate.update(
                        "INSERT INTO AiSubscription (TraineeID, PlanName, MonthlyFee, IsActive, ActivatedAt, FreeQuestionsUsed) VALUES (6, 'AI_PRO', 49.00, TRUE, CURRENT_TIMESTAMP, 0)");
            }
        }

        // Seed 1 initial quiz attempt & question stats for Trainee 1 so adaptive personalization is visible immediately
        Integer attemptCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM QuizAttempt", Integer.class);
        if (attemptCount == null || attemptCount == 0) {
            Integer traineeCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Trainee", Integer.class);
            Integer questionCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM TheoryQuestion", Integer.class);
            if (traineeCount != null && traineeCount >= 1 && questionCount != null && questionCount >= 12) {
                jdbcTemplate.update(
                        "INSERT INTO QuizAttempt (TraineeID, QuizMode, TopicFocus, TotalQuestions, CorrectCount, CreatedAt) VALUES (1, 'STANDARD', 'Mixed DRPCIV', 6, 4, CURRENT_TIMESTAMP)");
                // Correct answers on questions 1, 9, 13, 17; Missed answers on Priority (#2) and Speed Limits (#6)
                jdbcTemplate.update("INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong) VALUES (1, 1, 1, 0, FALSE)");
                jdbcTemplate.update("INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong) VALUES (1, 2, 1, 1, TRUE)");
                jdbcTemplate.update("INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong) VALUES (1, 6, 1, 1, TRUE)");
                jdbcTemplate.update("INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong) VALUES (1, 9, 1, 0, FALSE)");
                jdbcTemplate.update("INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong) VALUES (1, 13, 1, 0, FALSE)");
                jdbcTemplate.update("INSERT INTO TraineeQuestionStat (TraineeID, QuestionID, TimesAnswered, TimesWrong, LastWrong) VALUES (1, 17, 1, 0, FALSE)");
            }
        }
    }

    private void seedBucharestRoutesIfEmpty() {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM PracticeRoute", Integer.class);
        if (count != null && count > 0) {
            return;
        }

        // 1. Official DRPCIV Pipera Exam Simulation (Recommended)
        routeGeneratorService.generateAndSaveBucharestRoute(
                "Pipera (DRPCIV Exam HQ)", "Exam Simulation", 60,
                List.of("Roundabouts", "Heavy Intersections", "Tram & Bus Lanes"),
                "INSTRUCTOR", 3, true);

        // 2. Piata Victoriei & Arcul de Triumf Roundabout Mastery (Recommended)
        routeGeneratorService.generateAndSaveBucharestRoute(
                "Piata Victoriei & Arcul de Triumf", "Intermediate", 60,
                List.of("Roundabouts", "Parking Maneuvers"),
                "INSTRUCTOR", 5, true);

        // 3. Titan & Parcul IOR Beginner Loop (Recommended)
        routeGeneratorService.generateAndSaveBucharestRoute(
                "Titan & Parcul IOR", "Beginner", 30,
                List.of("Right-Hand Priority", "Parking Maneuvers"),
                "INSTRUCTOR", 4, true);

        // 4. Drumul Taberei & Cotroceni Exam Prep (Recommended)
        routeGeneratorService.generateAndSaveBucharestRoute(
                "Drumul Taberei & Cotroceni", "Exam Simulation", 90,
                List.of("Tram & Bus Lanes", "Roundabouts", "Heavy Intersections"),
                "INSTRUCTOR", 3, true);
    }

    private void seedDrpcivExamSyncIfEmpty() {
        Integer slotCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM DrpcivExamSlot", Integer.class);
        if (slotCount == null || slotCount == 0) {
            drpcivExamSyncService.syncAllWithDrpciv();
        }
    }

    private void seedPartnerClinicsIfEmpty() {
        Integer clinicCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM PartnerClinic", Integer.class);
        if (clinicCount == null || clinicCount == 0) {
            String sql = """
                    INSERT INTO PartnerClinic (ClinicName, ClinicType, District, Address, Phone, PriceRon, PartnerDiscountPct, Rating)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """;
            jdbcTemplate.update(sql, "MedDrive Clinic Pipera", "Both", "Sector 2 — Pipera",
                    "Sos. Pipera nr. 41 (lânga DRPCIV)", "0213104400", 160.00, 15, 4.9);
            jdbcTemplate.update(sql, "Clinica Auto Victoriei", "Medical", "Sector 1 — Piata Victoriei",
                    "Bd. Iancu de Hunedoara nr. 28", "0213125501", 150.00, 10, 4.8);
            jdbcTemplate.update(sql, "Cabinet Psihologic PsihoDrive", "Psychological", "Sector 3 — Titan / IOR",
                    "Bd. Nicolae Grigorescu nr. 45", "0213408899", 120.00, 15, 4.9);
            jdbcTemplate.update(sql, "Centrul Medical Drumul Taberei", "Both", "Sector 6 — Drumul Taberei",
                    "Bd. Drumul Taberei nr. 64", "0214132210", 155.00, 10, 4.7);
            jdbcTemplate.update(sql, "Cabinet Psihologic Unirii", "Psychological", "Sector 4 — Piata Unirii",
                    "Bd. Dimitrie Cantemir nr. 14", "0213367711", 115.00, 10, 4.8);
        }

        // Seed 1 completed Medical certificate for Trainee 1 so her dosar shows Medical Ready & Psych Pending
        Integer apptCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM ClinicAppointment", Integer.class);
        if (apptCount == null || apptCount == 0) {
            Integer traineeCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM Trainee", Integer.class);
            if (traineeCount != null && traineeCount >= 1) {
                jdbcTemplate.update("""
                        INSERT INTO ClinicAppointment (TraineeID, ClinicID, CertificateType, AppointmentDate, AppointmentTime, Status, CertificateCode)
                        VALUES (1, 1, 'Medical', ?, '09:30', 'Completed', 'FISA-MED-B-2026-4102')
                        """, java.sql.Date.valueOf(LocalDate.now().minusDays(10)));
            }
        }
    }

    /**
     * Migrates any legacy pre-December 2026 Session & Exam rows in a persistent local H2 DB
     * to start from December 2026 onward (completed in Dec 2026; upcoming in late Dec 2026 & Jan 2027),
     * while leaving Instructor HireDate (years of experience) untouched.
     */
    private void migrateSessionAndExamDatesToDec2026() {
        LocalDate decStart = LocalDate.of(2026, 12, 1);

        // 1. Migrate any Exam dated before Dec 2026
        List<Map<String, Object>> exams = jdbcTemplate.queryForList(
                "SELECT ExamID, ScheduledDate, Status FROM Exam ORDER BY ExamID");
        int pastExamDay = 4;
        int futureExamOffset = 2; // Dec 30, Jan 6, Jan 13, Jan 20...
        for (Map<String, Object> row : exams) {
            java.sql.Date sqlDate = (java.sql.Date) row.get("SCHEDULEDDATE");
            if (sqlDate == null) continue;
            LocalDate d = sqlDate.toLocalDate();
            if (!d.isBefore(decStart)) continue;

            Integer examId = ((Number) row.get("EXAMID")).intValue();
            String status = String.valueOf(row.get("STATUS"));
            LocalDate target;
            if ("Scheduled".equalsIgnoreCase(status)) {
                target = LocalDate.now().plusDays(futureExamOffset);
                futureExamOffset += 7;
            } else {
                target = LocalDate.of(2026, 12, Math.min(23, pastExamDay));
                pastExamDay = pastExamDay < 22 ? pastExamDay + 2 : 5;
            }
            jdbcTemplate.update("UPDATE Exam SET ScheduledDate = ? WHERE ExamID = ?",
                    java.sql.Date.valueOf(target), examId);
        }

        // 2. Migrate any Session dated before Dec 2026 (preserving time of day & duration)
        List<Map<String, Object>> sessions = jdbcTemplate.queryForList(
                "SELECT SessionID, StartDateTime, EndDateTime, Status FROM Session ORDER BY SessionID");
        int pastSessionDay = 4;
        int futureSessionOffset = 2; // Dec 30, Jan 4, Jan 8...
        for (Map<String, Object> row : sessions) {
            Timestamp startTs = (Timestamp) row.get("STARTDATETIME");
            Timestamp endTs = (Timestamp) row.get("ENDDATETIME");
            if (startTs == null || endTs == null) continue;
            LocalDateTime start = startTs.toLocalDateTime();
            LocalDateTime end = endTs.toLocalDateTime();
            if (!start.toLocalDate().isBefore(decStart)) continue;

            Integer sessionId = ((Number) row.get("SESSIONID")).intValue();
            String status = String.valueOf(row.get("STATUS"));
            LocalDate targetDate;
            if ("Scheduled".equalsIgnoreCase(status)) {
                targetDate = LocalDate.now().plusDays(futureSessionOffset);
                futureSessionOffset += 4;
            } else {
                targetDate = LocalDate.of(2026, 12, Math.min(23, pastSessionDay));
                pastSessionDay = pastSessionDay < 22 ? pastSessionDay + 2 : 5;
            }
            long durationMins = java.time.Duration.between(start, end).toMinutes();
            LocalDateTime newStart = LocalDateTime.of(targetDate, start.toLocalTime());
            LocalDateTime newEnd = newStart.plusMinutes(Math.max(30, durationMins));
            jdbcTemplate.update("UPDATE Session SET StartDateTime = ?, EndDateTime = ? WHERE SessionID = ?",
                    Timestamp.valueOf(newStart), Timestamp.valueOf(newEnd), sessionId);
        }

        // 3. Ensure there are upcoming open availability slots in January 2027 too
        Integer jan2027Slots = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM InstructorAvailability WHERE StartDateTime >= TIMESTAMP '2027-01-01 00:00:00'",
                Integer.class);
        if (jan2027Slots != null && jan2027Slots == 0) {
            List<Integer> instructorIds = jdbcTemplate.queryForList(
                    "SELECT InstructorID FROM Instructor ORDER BY InstructorID", Integer.class);
            String insertSlot = "INSERT INTO InstructorAvailability (InstructorID, StartDateTime, EndDateTime, IsBooked, Notes) VALUES (?, ?, ?, FALSE, ?)";
            for (int idx = 0; idx < instructorIds.size(); idx++) {
                Integer instructorId = instructorIds.get(idx);
                LocalDate janDay1 = LocalDate.of(2027, 1, 5 + (idx % 2));
                LocalDate janDay2 = LocalDate.of(2027, 1, 11 + (idx % 3));
                jdbcTemplate.update(insertSlot, instructorId,
                        Timestamp.valueOf(LocalDateTime.of(janDay1, LocalTime.of(10, 0))),
                        Timestamp.valueOf(LocalDateTime.of(janDay1, LocalTime.of(11, 30))),
                        "Bucharest exam route simulation");
                jdbcTemplate.update(insertSlot, instructorId,
                        Timestamp.valueOf(LocalDateTime.of(janDay2, LocalTime.of(14, 0))),
                        Timestamp.valueOf(LocalDateTime.of(janDay2, LocalTime.of(15, 30))),
                        "Parking maneuvers & roundabouts");
            }
        }

        // 4. Refresh Bucharest DRPCIV exam slots (spanning late Dec 2026 & Jan 2027)
        drpcivExamSyncService.syncSlotsWithDrpciv();

        // 5. Migrate any Trainee EnrollmentDate before 2026 into 2026 (preserving month & day)
        List<Map<String, Object>> trainees = jdbcTemplate.queryForList(
                "SELECT TraineeID, EnrollmentDate FROM Trainee");
        for (Map<String, Object> row : trainees) {
            java.sql.Date sqlDate = (java.sql.Date) row.get("ENROLLMENTDATE");
            if (sqlDate == null) continue;
            LocalDate d = sqlDate.toLocalDate();
            if (d.getYear() >= 2026) continue;

            Integer traineeId = ((Number) row.get("TRAINEEID")).intValue();
            int safeDay = Math.min(d.getDayOfMonth(), java.time.YearMonth.of(2026, d.getMonthValue()).lengthOfMonth());
            LocalDate updated = LocalDate.of(2026, d.getMonthValue(), safeDay);
            jdbcTemplate.update("UPDATE Trainee SET EnrollmentDate = ? WHERE TraineeID = ?",
                    java.sql.Date.valueOf(updated), traineeId);
        }

        // 6. Sync any open availability slots that overlap existing scheduled/completed sessions
        jdbcTemplate.update("""
                UPDATE InstructorAvailability a
                SET IsBooked = TRUE,
                    SessionID = (
                        SELECT s.SessionID FROM Session s
                        WHERE s.InstructorID = a.InstructorID
                          AND s.Status != 'Cancelled'
                          AND s.StartDateTime < a.EndDateTime
                          AND s.EndDateTime > a.StartDateTime
                        ORDER BY s.SessionID DESC
                        LIMIT 1
                    )
                WHERE a.IsBooked = FALSE
                  AND EXISTS (
                      SELECT 1 FROM Session s
                      WHERE s.InstructorID = a.InstructorID
                        AND s.Status != 'Cancelled'
                        AND s.StartDateTime < a.EndDateTime
                        AND s.EndDateTime > a.StartDateTime
                  )
                """);

        // 7. Clean up any duplicate Cancelled practical sessions where the same trainee already rebooked the exact slot
        jdbcTemplate.update("""
                DELETE FROM Session s1
                WHERE s1.SessionType = 'Practical'
                  AND s1.Status = 'Cancelled'
                  AND EXISTS (
                      SELECT 1 FROM Session s2
                      WHERE s2.TraineeID = s1.TraineeID
                        AND s2.InstructorID = s1.InstructorID
                        AND s2.StartDateTime = s1.StartDateTime
                        AND s2.EndDateTime = s1.EndDateTime
                        AND s2.Status = 'Scheduled'
                  )
                """);
    }
}
