SET MODE MySQL;

CREATE TABLE IF NOT EXISTS AppUser (
    UserID INTEGER PRIMARY KEY AUTO_INCREMENT,
    Username VARCHAR(50) UNIQUE NOT NULL,
    Password VARCHAR(255) NOT NULL,
    Email VARCHAR(100) UNIQUE NOT NULL,
    Role VARCHAR(20) NOT NULL CHECK(Role IN ('ADMIN', 'INSTRUCTOR', 'TRAINEE')),
    IsActive BOOLEAN DEFAULT TRUE,
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS Administrator (
    AdminID INTEGER PRIMARY KEY AUTO_INCREMENT,
    UserID INTEGER UNIQUE NOT NULL,
    FirstName VARCHAR(50) NOT NULL,
    LastName VARCHAR(50) NOT NULL,
    Phone VARCHAR(20) CHECK(LENGTH(Phone) = 10 AND Phone REGEXP '^[0-9]+$'),
    FOREIGN KEY (UserID) REFERENCES AppUser(UserID) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS Instructor (
    InstructorID INTEGER PRIMARY KEY AUTO_INCREMENT,
    UserID INTEGER UNIQUE NOT NULL,
    FirstName VARCHAR(50) NOT NULL,
    LastName VARCHAR(50) NOT NULL,
    Phone VARCHAR(20) NOT NULL CHECK(LENGTH(Phone) = 10 AND Phone REGEXP '^[0-9]+$'),
    HireDate DATE,
    FOREIGN KEY (UserID) REFERENCES AppUser(UserID) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS Trainee (
    TraineeID INTEGER PRIMARY KEY AUTO_INCREMENT,
    UserID INTEGER UNIQUE NOT NULL,
    FirstName VARCHAR(50) NOT NULL,
    LastName VARCHAR(50) NOT NULL,
    SSN CHAR(13) UNIQUE NOT NULL,
    Address VARCHAR(100),
    Phone VARCHAR(20) NOT NULL CHECK(LENGTH(Phone) = 10 AND Phone REGEXP '^[0-9]+$'),
    EnrollmentDate DATE,
    LicenseCategory VARCHAR(5) NOT NULL CHECK(LicenseCategory IN
        ('A', 'A1', 'A2', 'B', 'B1', 'C', 'C1', 'C+E', 'D', 'D1', 'D+E')
    ),
    Status VARCHAR(20) CHECK(Status IN ('Active', 'Completed')),
    AssignedInstructorID INTEGER NOT NULL,
    FOREIGN KEY (UserID) REFERENCES AppUser(UserID) ON DELETE CASCADE,
    FOREIGN KEY (AssignedInstructorID) REFERENCES Instructor(InstructorID)
);

CREATE TABLE IF NOT EXISTS Car (
    CarID INTEGER PRIMARY KEY AUTO_INCREMENT,
    LicensePlate VARCHAR(10) UNIQUE NOT NULL CHECK(
        LicensePlate REGEXP '^[A-Z]-[0-9]{2}-[A-Z]{3}$' OR
        LicensePlate REGEXP '^[A-Z]-[0-9]{3}-[A-Z]{3}$' OR
        LicensePlate REGEXP '^[A-Z]{2}-[0-9]{2}-[A-Z]{3}$' OR
        LicensePlate REGEXP '^[A-Z]{2}-[0-9]{3}-[A-Z]{3}$'
    ),
    Brand VARCHAR(20),
    Model VARCHAR(20),
    TransmissionType VARCHAR(20) CHECK(TransmissionType IN ('Manual', 'Automatic')),
    AssignedInstructorID INTEGER UNIQUE NOT NULL,
    FOREIGN KEY (AssignedInstructorID) REFERENCES Instructor(InstructorID)
);

CREATE TABLE IF NOT EXISTS Payment (
    PaymentID INTEGER PRIMARY KEY AUTO_INCREMENT,
    Amount DECIMAL(10,2) NOT NULL,
    PaymentDate DATE,
    PaymentMethod VARCHAR(15) CHECK(PaymentMethod IN ('Cash', 'Card')),
    Details VARCHAR(100),
    TraineeID INTEGER NOT NULL,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID)
);

CREATE TABLE IF NOT EXISTS Exam (
    ExamID INTEGER PRIMARY KEY AUTO_INCREMENT,
    ExamType VARCHAR(20) NOT NULL CHECK(ExamType IN ('Practical', 'Theoretical')),
    ScheduledDate DATE NOT NULL,
    Status VARCHAR(20) CHECK(Status IN ('Scheduled', 'Completed', 'Passed', 'Failed', 'Cancelled')),
    TraineeID INTEGER NOT NULL,
    DrpcivConfirmationCode VARCHAR(40),
    ExamCenter VARCHAR(120),
    SlotTime VARCHAR(20),
    DrpcivSyncStatus VARCHAR(25) DEFAULT 'LOCAL_ONLY',
    LastSyncedAt TIMESTAMP,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID)
);

-- Ensure existing Exam databases receive DRPCIV sync columns safely
ALTER TABLE Exam ADD COLUMN IF NOT EXISTS DrpcivConfirmationCode VARCHAR(40);
ALTER TABLE Exam ADD COLUMN IF NOT EXISTS ExamCenter VARCHAR(120);
ALTER TABLE Exam ADD COLUMN IF NOT EXISTS SlotTime VARCHAR(20);
ALTER TABLE Exam ADD COLUMN IF NOT EXISTS DrpcivSyncStatus VARCHAR(25) DEFAULT 'LOCAL_ONLY';
ALTER TABLE Exam ADD COLUMN IF NOT EXISTS LastSyncedAt TIMESTAMP;

CREATE TABLE IF NOT EXISTS Session (
    SessionID INTEGER PRIMARY KEY AUTO_INCREMENT,
    SessionType VARCHAR(20) NOT NULL CHECK(SessionType IN ('Practical', 'Theoretical')),
    StartDateTime TIMESTAMP NOT NULL,
    EndDateTime TIMESTAMP NOT NULL,
    Status VARCHAR(20) CHECK(Status IN ('Scheduled', 'Completed', 'Cancelled')),
    InstructorFeedback VARCHAR(255),
    InstructorID INTEGER NOT NULL,
    TraineeID INTEGER,
    FOREIGN KEY (InstructorID) REFERENCES Instructor(InstructorID),
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID)
);

CREATE TABLE IF NOT EXISTS Trainee_Session (
    TraineeID INTEGER NOT NULL,
    SessionID INTEGER NOT NULL,
    PRIMARY KEY (TraineeID, SessionID),
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE,
    FOREIGN KEY (SessionID) REFERENCES Session(SessionID) ON DELETE CASCADE
);

-- Self-Service Scheduling: Instructor Availability Slots
CREATE TABLE IF NOT EXISTS InstructorAvailability (
    SlotID INTEGER PRIMARY KEY AUTO_INCREMENT,
    InstructorID INTEGER NOT NULL,
    StartDateTime TIMESTAMP NOT NULL,
    EndDateTime TIMESTAMP NOT NULL,
    IsBooked BOOLEAN DEFAULT FALSE,
    SessionID INTEGER,
    Notes VARCHAR(200),
    FOREIGN KEY (InstructorID) REFERENCES Instructor(InstructorID) ON DELETE CASCADE,
    FOREIGN KEY (SessionID) REFERENCES Session(SessionID) ON DELETE SET NULL
);

-- Transparent Instructor Selection: Trainee Reviews & Ratings
CREATE TABLE IF NOT EXISTS InstructorReview (
    ReviewID INTEGER PRIMARY KEY AUTO_INCREMENT,
    InstructorID INTEGER NOT NULL,
    TraineeID INTEGER NOT NULL,
    Rating INTEGER NOT NULL CHECK(Rating >= 1 AND Rating <= 5),
    Comment VARCHAR(500),
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (InstructorID, TraineeID),
    FOREIGN KEY (InstructorID) REFERENCES Instructor(InstructorID) ON DELETE CASCADE,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE
);

-- AI Study Hub: DRPCIV-style Theory Question Bank
CREATE TABLE IF NOT EXISTS TheoryQuestion (
    QuestionID INTEGER PRIMARY KEY AUTO_INCREMENT,
    Topic VARCHAR(50) NOT NULL,
    Difficulty VARCHAR(20) NOT NULL CHECK(Difficulty IN ('Easy', 'Medium', 'Hard')),
    QuestionText VARCHAR(500) NOT NULL,
    OptionA VARCHAR(255) NOT NULL,
    OptionB VARCHAR(255) NOT NULL,
    OptionC VARCHAR(255) NOT NULL,
    CorrectOption CHAR(1) NOT NULL CHECK(CorrectOption IN ('A', 'B', 'C')),
    Explanation VARCHAR(600) NOT NULL
);

-- AI Study Hub: Completed Quiz Attempts
CREATE TABLE IF NOT EXISTS QuizAttempt (
    AttemptID INTEGER PRIMARY KEY AUTO_INCREMENT,
    TraineeID INTEGER NOT NULL,
    QuizMode VARCHAR(30) NOT NULL,
    TopicFocus VARCHAR(50),
    TotalQuestions INTEGER NOT NULL,
    CorrectCount INTEGER NOT NULL,
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE
);

-- AI Study Hub: Per-Trainee Question Mastery (powers adaptive personalized quizzes)
CREATE TABLE IF NOT EXISTS TraineeQuestionStat (
    TraineeID INTEGER NOT NULL,
    QuestionID INTEGER NOT NULL,
    TimesAnswered INTEGER DEFAULT 0,
    TimesWrong INTEGER DEFAULT 0,
    LastWrong BOOLEAN DEFAULT FALSE,
    LastAnsweredAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (TraineeID, QuestionID),
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE,
    FOREIGN KEY (QuestionID) REFERENCES TheoryQuestion(QuestionID) ON DELETE CASCADE
);

-- AI Study Hub: Optional AI Premium Plan (Taxa servicii AI pentru elevi)
CREATE TABLE IF NOT EXISTS AiSubscription (
    SubscriptionID INTEGER PRIMARY KEY AUTO_INCREMENT,
    TraineeID INTEGER UNIQUE NOT NULL,
    PlanName VARCHAR(30) NOT NULL DEFAULT 'FREE',
    MonthlyFee DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    IsActive BOOLEAN DEFAULT FALSE,
    ActivatedAt TIMESTAMP,
    FreeQuestionsUsed INTEGER DEFAULT 0,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE
);

-- AI Study Hub: Traffic-Law Q&A Chat History
CREATE TABLE IF NOT EXISTS AiChatMessage (
    MessageID INTEGER PRIMARY KEY AUTO_INCREMENT,
    TraineeID INTEGER NOT NULL,
    UserQuestion VARCHAR(600) NOT NULL,
    AiAnswer VARCHAR(2000) NOT NULL,
    MatchedTopic VARCHAR(50),
    PoweredBy VARCHAR(40) NOT NULL,
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE
);

-- Interactive Route Generator: Saved Bucharest Practice & Exam Routes
CREATE TABLE IF NOT EXISTS PracticeRoute (
    RouteID INTEGER PRIMARY KEY AUTO_INCREMENT,
    RouteName VARCHAR(120) NOT NULL,
    City VARCHAR(50) NOT NULL DEFAULT 'Bucharest',
    StartZone VARCHAR(80) NOT NULL,
    Difficulty VARCHAR(25) NOT NULL CHECK(Difficulty IN ('Beginner', 'Intermediate', 'Exam Simulation')),
    EstimatedMinutes INTEGER NOT NULL,
    DistanceKm DECIMAL(5,1) NOT NULL,
    FocusSkills VARCHAR(200),
    CheckpointsJson VARCHAR(4000) NOT NULL,
    Tips VARCHAR(600),
    CreatedByRole VARCHAR(20) NOT NULL,
    CreatedByUserID INTEGER,
    IsRecommended BOOLEAN DEFAULT FALSE,
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Bucharest DRPCIV Exam Sync: Available Official Exam Center Slots (Simulated Gateway)
CREATE TABLE IF NOT EXISTS DrpcivExamSlot (
    DrpcivSlotID INTEGER PRIMARY KEY AUTO_INCREMENT,
    ExternalSlotCode VARCHAR(40) UNIQUE NOT NULL,
    ExamType VARCHAR(20) NOT NULL CHECK(ExamType IN ('Practical', 'Theoretical')),
    ExamCenter VARCHAR(120) NOT NULL,
    ExamDate DATE NOT NULL,
    SlotTime VARCHAR(20) NOT NULL,
    TotalSeats INTEGER NOT NULL,
    AvailableSeats INTEGER NOT NULL,
    LastSyncedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Partner Medical & Psychological Clinics (Clinici si cabinete psihologice)
CREATE TABLE IF NOT EXISTS PartnerClinic (
    ClinicID INTEGER PRIMARY KEY AUTO_INCREMENT,
    ClinicName VARCHAR(120) NOT NULL,
    ClinicType VARCHAR(30) NOT NULL CHECK(ClinicType IN ('Medical', 'Psychological', 'Both')),
    District VARCHAR(60) NOT NULL,
    Address VARCHAR(180) NOT NULL,
    Phone VARCHAR(20) NOT NULL,
    PriceRon DECIMAL(10,2) NOT NULL,
    PartnerDiscountPct INTEGER DEFAULT 10,
    Rating DECIMAL(3,1) DEFAULT 4.8
);

CREATE TABLE IF NOT EXISTS ClinicAppointment (
    AppointmentID INTEGER PRIMARY KEY AUTO_INCREMENT,
    TraineeID INTEGER NOT NULL,
    ClinicID INTEGER NOT NULL,
    CertificateType VARCHAR(30) NOT NULL CHECK(CertificateType IN ('Medical', 'Psychological')),
    AppointmentDate DATE NOT NULL,
    AppointmentTime VARCHAR(20) NOT NULL,
    Status VARCHAR(25) NOT NULL CHECK(Status IN ('Booked', 'Completed', 'Cancelled')),
    CertificateCode VARCHAR(40),
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE,
    FOREIGN KEY (ClinicID) REFERENCES PartnerClinic(ClinicID) ON DELETE CASCADE
);

-- SaaS Revenue Model: School Subscription & Enrollment Intermediation Commission
CREATE TABLE IF NOT EXISTS SchoolSubscription (
    SchoolSubID INTEGER PRIMARY KEY AUTO_INCREMENT,
    SchoolName VARCHAR(120) NOT NULL,
    City VARCHAR(60) NOT NULL DEFAULT 'Bucharest',
    PlanTier VARCHAR(30) NOT NULL CHECK(PlanTier IN ('STARTER', 'PRO', 'ENTERPRISE')),
    MonthlyFee DECIMAL(10,2) NOT NULL,
    CommissionRatePct DECIMAL(5,2) NOT NULL DEFAULT 5.00,
    IsActive BOOLEAN DEFAULT TRUE,
    UpdatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- Admin-Approved Instructor Change Requests submitted by Trainees
CREATE TABLE IF NOT EXISTS InstructorChangeRequest (
    RequestID INTEGER PRIMARY KEY AUTO_INCREMENT,
    TraineeID INTEGER NOT NULL,
    CurrentInstructorID INTEGER NOT NULL,
    RequestedInstructorID INTEGER NOT NULL,
    Reason VARCHAR(300),
    Status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK(Status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CreatedAt TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (TraineeID) REFERENCES Trainee(TraineeID) ON DELETE CASCADE,
    FOREIGN KEY (CurrentInstructorID) REFERENCES Instructor(InstructorID) ON DELETE CASCADE,
    FOREIGN KEY (RequestedInstructorID) REFERENCES Instructor(InstructorID) ON DELETE CASCADE
);
