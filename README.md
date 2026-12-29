# Driving School Management System — Bucharest Web MVP

A full-stack **Java 21 / Spring Boot 3.2** web platform built for driving schools in Bucharest, implementing every core activity, value proposition, partner workflow, and revenue stream from the project's **Business Model Canvas**.

---

## Business Model Canvas → Implemented Features

| Canvas Block | Requirement | Implemented Feature & URL |
|---|---|---|
| **Value Propositions** | *Control asupra programărilor de către cursanți și instructori* | **Self-Service Booking**: Instructors publish open slots (`/instructor/availability`) and manage lessons (`/instructor/schedule`); Trainees book & cancel practical sessions with overlap protection (`/trainee/book`, `/trainee/sessions`). |
| **Value Propositions & Customer Relationships** | *Transparență în alegerea instructorului pe baza recenziilor* & *Marketing gratuit pentru instructorii cu feedback pozitiv* | **Instructor Directory & Verified Reviews**: Ranked directory filterable by Manual/Automatic car (`/trainee/instructors`), 1–5★ verified reviews (`/trainee/instructors/{id}`), 1-click instructor switching, and automatic **🏆 Top Rated** badges (4.5★+ with 2+ reviews) visible across Trainee, Instructor (`/instructor/reviews`), and Admin portals. |
| **Key Activities & Value Propositions** | *Generare de teste personalizate și învățare asistată + Q&A AI* | **AI Study Hub** (`/trainee/ai-hub`): 24-question Romanian DRPCIV bank across 6 topics, adaptive **Personalized AI Quizzes** prioritizing missed questions & weak topics, and a dual-mode **AI Traffic-Law Tutor** (built-in OUG 195/2002 English/Romanian engine + optional live Gemini API via `GEMINI_API_KEY`). |
| **Key Activities** | *Generare de rute* | **Bucharest Route Generator** (`/trainee/routes`, `/instructor/routes`): Interactive Leaflet + OpenStreetMap/OSRM map across 6 real Bucharest driving & exam zones (*Pipera DRPCIV HQ, Piața Victoriei & Arcul de Triumf, Piața Unirii & Alba Iulia, Drumul Taberei, Titan & IOR, Militari & Lujerului*) with GPS checkpoints, skill filters, and examiner tips. |
| **Key Activities & Key Partners** | *Programări examene teoretice & practice sincronizate DRPCIV* | **Bucharest DRPCIV Exam Sync** (`/trainee/exams`, `/admin/exams`): API-ready `DrpcivGateway` abstraction backed by `MockDrpcivGateway` simulating Bucharest DGPCI (*Șos. Pipera 49* + exam zones), Romanian eligibility checks (30h practical + Sala + medical/psych dosar), 1-click booking with `DRPCIV-...` confirmation codes, cancellation seat release, and Admin school-wide sync. |
| **Key Partners** | *Clinici și cabinete psihologice* | **Bucharest Partner Clinics** (`/trainee/clinics`): Accredited Bucharest medical & psychological clinics with partner discounts, *Fișa Medicală* & *Aviz Psihologic* appointment booking, certificate issuance, and automatic status reflection in the DRPCIV eligibility checklist. |
| **Key Partners & Revenue Streams** | *Servicii plată*, *Abonament SaaS*, *Comision de intermediere*, *Taxă servicii AI pentru elevi* | **Online Payments & 3-Stream SaaS Revenue Dashboard**: Simulated online card checkout for trainees (`/trainee/payments`), live **AI Pro (49 RON/mo)** trainee subscription toggle, configurable **School SaaS Plan** (`STARTER 299` / `PRO 499` / `ENTERPRISE 899 RON/mo`), and automatic enrollment intermediation commission calculation on `/admin/dashboard`. |

---

## Tech Stack & Architecture
- **Backend**: Java 21, Spring Boot 3.2.1, Spring Web MVC, Spring Security (BCrypt + CSRF + Role-Based Access Control), Spring JDBC (`JdbcTemplate`).
- **Database**: Embedded H2 file database (`./data/driving_school`) with idempotent `schema.sql` DDL and automatic startup seeding & constraint migration via `DatabaseInitializer`.
- **Frontend**: Thymeleaf templates with responsive CSS, Leaflet 1.9.4 + OpenStreetMap tiles + OSRM driving router (with automatic offline polyline fallback).
- **External Integrations (MVP-Safe Design)**:
  - **DRPCIV Sync**: Isolated behind `DrpcivGateway` (`MockDrpcivGateway` active; swap in accredited DGPCI client without changing business logic).
  - **AI Tutor**: Works offline out-of-the-box via a built-in OUG 195/2002 knowledge engine; automatically upgrades to live **Google Gemini** if `GEMINI_API_KEY` is provided.

---

## How to Run

### Option 1: IntelliJ IDEA
1. Open the `Driving-school-management-system` folder in IntelliJ IDEA.
2. Let Maven sync `pom.xml`.
3. Run `com.drivingschool.DrivingSchoolApplication`.

### Option 2: Terminal (Maven)
```bash
cd Driving-school-management-system
mvn spring-boot:run
```
*(Optional: set `export GEMINI_API_KEY=your_key` before running to enable live Gemini responses in the AI Tutor.)*

### Access URLs
- **Web App**: http://localhost:8080
- **H2 Database Console**: http://localhost:8080/h2-console
  - JDBC URL: `jdbc:h2:file:./data/driving_school;AUTO_SERVER=TRUE`
  - Username: `sa` | Password: *(empty)*

---

## Demo Accounts (Password: `password123`)

| Role | Username | Password | Best Flows to Demo |
|---|---|---|---|
| **Trainee** | `stanciu.andreea` | `password123` | Self-service booking, Instructor reviews/switching, AI Study Hub + AI Pro toggle, Bucharest Route Generator, Partner Clinics, DRPCIV Exam Sync, Online Card Payment |
| **Instructor** | `popescu.marian` | `password123` | Publish availability slots, complete lessons & write feedback, Bucharest Recommended Routes, Reviews & Top Rated status |
| **Admin** | `admin` | `password123` | 3-stream SaaS & Commission Dashboard (plan switcher), DRPCIV school-wide exam sync, Instructor ratings, full CRUD |

---

## Suggested 5-Minute Live Demo Script
1. **Login as Trainee (`stanciu.andreea`)**:
   - **Self-Service Booking**: Open **🗓️ Book a Lesson**, reserve an open slot, then cancel it under **My Sessions**.
   - **Transparent Instructor Selection**: Open **⭐ Instructors & Reviews**, filter by Automatic/Manual, inspect **🏆 Top Rated** profiles, and submit a star review.
   - **AI Study Hub**: Open **🤖 AI Study Hub**, ask the AI Tutor a question (English or Romanian), toggle **⚡ Activate AI Pro (49 RON/mo)**, and generate a **🧠 Personalized AI Quiz** showing `🔁 Previously Missed` questions.
   - **Bucharest Routes**: Open **🗺️ Bucharest Routes**, inspect **Pipera (DRPCIV Exam HQ)** on the interactive map, and generate a new **Exam Simulation** route in another Bucharest zone.
   - **Partner Clinics & DRPCIV Exam Sync**: Book an **Aviz Psihologic** at **🏥 Clinics & Dosar** → mark issued → open **🏛️ DRPCIV Exams** to see **Dosar Complete**, test the 30h rule + **🧪 Demo Override**, and receive a synced `DRPCIV-B-...` code.
   - **Online Payment**: Open **💰 My Payments** and pay an installment via simulated card checkout.
2. **Login as Instructor (`popescu.marian`)**:
   - Publish a new open slot (**🕒 Manage Availability**), manage sessions (**📅 Manage My Schedule**), and check **⭐ My Reviews**.
3. **Login as Admin (`admin`)**:
   - Inspect the **💼 Platform Revenue Streams & SaaS Subscription** panel (showing live SaaS fee, updated enrollment commission, and updated AI Pro revenue) and trigger **🔄 Sync All with DRPCIV** on **📝 Exams**.

---

## Running Automated Tests
```bash
mvn test
```
Covers authentication, all role portals, self-service booking/cancellation, instructor reviews/selection, AI Pro gating & adaptive quizzes, Bucharest route generation, DRPCIV exam sync & legacy constraint migration, partner clinic dosar clearance, online payments, and SaaS revenue calculations.
