# StudyFlow — 6-Day Team Game Plan (Target: Before Friday, Dec 11)

## What We Are Building (In Simple Terms)
**StudyFlow** is a student planner website where a student can:
1. **Create an account & manage schedules** (e.g., *"1st Semester 2026"* or *"Finals Review"*).
2. **Upload or paste their class schedule** (photo, PDF, or text) and let AI automatically read the classes.
3. **Double-check and fix** any mistakes the AI made before adding the classes to their calendar.
4. **View a Monday–Sunday weekly timetable**, add personal or study blocks, set priority tags (`HIGH`, `MED`, `LOW`) and colors, add to-do checklists, and set reminder alerts.

---

## How We Divided the Work (3-Person Team)
We split the app into **3 independent parts** so nobody has to wait for someone else to finish before starting their work:

### 1. Andrei — Accounts & Schedule Switcher (`User` & `Schedule`)
- **What this covers:** Registering, logging in, and creating, switching, or deleting schedules.
- **Screens to build:**
    - Login & Register screen.
    - Top navigation bar where users switch between their saved schedules.

### 2. Teammate 2 — Schedule Upload & AI Reader (`SubmittedSchedule` & `AIOCRPipeline`)
- **What this covers:** Letting the user upload a schedule file or paste text, extracting the class details, and letting the user verify/edit them.
- **Screens to build:**
    - **Import Schedule popup:** Upload an image/PDF or paste raw text.
    - **Verification Review table:** Shows extracted classes so the user can fix typos and click **"Confirm All"**.
- **Smart Shortcut:** From Saturday to Wednesday, this upload button will return **3–4 sample classes automatically** so we can test the whole website early. We will plug in the real AI reader on **Thursday**.

### 3. Teammate 3 — Weekly Calendar, Notes & Reminders (`TimeBlock`, `BlockNote`, & `Reminder`)
- **What this covers:** The main Monday–Sunday schedule grid, adding study/personal blocks, colors, priorities, checklists, and reminders.
- **Screens to build:**
    - **MON–SUN Weekly Grid:** Displays all confirmed classes and custom blocks with color themes and priority badges.
    - **Add / Edit Block popup:** Lets users create Study/Personal blocks, attach a to-do checklist, and pick a reminder time (e.g., *15 minutes before class*).

---

## Day-by-Day Schedule (Saturday, Dec 5 – Thursday, Dec 10)

### Weekend (Sat, Dec 5 – Sun, Dec 6): Build the Engine (Backend & Database)
- **Goal:** Set up our MySQL database on each laptop and finish all backend data endpoints so our app can save and load users, schedules, classes, notes, and reminders.
- **Check-in:** By Sunday night, each member tests their own backend features using sample data.

### Early Week (Mon, Dec 7 – Tue, Dec 8): Build the Screens (React Frontend)
- **Goal:** Build the 4 main screens (Login, Weekly Grid, Import & Verify, and Block Details popup) and connect them to our backend.
- **Check-in:** By Tuesday night, every button and form works on our own laptops.

### Mid-Week (Wed, Dec 9): Combine Everything & Update Excel
- **Goal:** Merge all 3 teammates' work together into one unified app on GitHub and test the full user journey from Login to Weekly Grid.
- **Documentation Update:** Take screenshots of our working screens and paste them into the **Prototype** tab of our Excel file (`VerdunVarquezMendoza_StudyFlow.xlsx`).

### Final Prep (Thu, Dec 10): Real AI Integration, Hosting & Practice
- **Goal:**
    1. Connect the **real AI/OCR reader** to replace our sample upload data.
    2. Put the app online (Frontend on **Vercel**, Backend on **Render**, Database on **Cloud MySQL**) *if a live public link is required*—or prepare one laptop to run everything smoothly offline/locally.
    3. Create one clean demo account with a realistic schedule and practice our presentation for Friday.

---

## 3 Golden Rules So Nothing Breaks
1. **Stay in your own files:** Only edit the code files assigned to your module so our work merges cleanly without conflicts.
2. **Don't push your personal database password:** Run `git update-index --assume-unchanged src/main/resources/application.properties` once so your local MySQL password stays private on your laptop.
3. **Test before sharing:** Always make sure the project runs without errors before uploading your changes to GitHub.g