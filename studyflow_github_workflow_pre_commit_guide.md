# StudyFlow — Team GitHub Workflow & Pre-Commit Guide

This guide walks our 3-person **StudyFlow** Spring Boot team (`com.cituccs.sims`) through setting up Git, working on separate branches, checking code **before** committing, and merging safely into `main` without breaking anyone else's work.

## 1. Team Branch & File Ownership Rules

To prevent merge conflicts while developing independently, each member works on their **own branch** and only edits their **assigned files**:

| Member | Git Branch Name | Assigned Entities / Files (`com.cituccs.sims.Entity`) | 
| ----- | ----- | ----- | 
| **Member 1 (Dave)** | `feature/user-schedule` | `User.java`, `Schedule.java` | 
| **Member 2** | `feature/ocr-timeblock` | `SubmittedSchedule.java`, `TimeBlock.java` | 
| **Member 3** | `feature/notes-reminders` | `BlockNote.java`, `Reminder.java` | 

> **Golden Rule:** Never push directly to `main` while testing, and never edit a teammate's `.java` file inside your own branch unless the team agrees during integration.

## 2. One-Time Setup (Cloning the Repository)

If a teammate does not have the project on their laptop yet:

1. Copy the repository HTTPS URL from GitHub (e.g., `https://github.com/your-org/studyflow-backend.git`).

2. Open **Terminal** (or Git Bash / VS Code Terminal / IntelliJ Terminal) in the folder where you keep projects and run:

   ```
   git clone https://github.com/your-org/studyflow-backend.git
   cd studyflow-backend
   
   
   ```

3. Configure your Git identity (so your commits show your real name):

   ```
   git config user.name "Your Full Name"
   git config user.email "your-github-email@example.com"
   
   
   ```

4. Create and switch to **your assigned branch**:

   ```
   git checkout -b feature/ocr-timeblock
   
   
   ```

   *(Replace `feature/ocr-timeblock` with your own branch name from the table above.)*

## 3. Daily Workflow: Before You Start Coding

Always pull the latest changes from `main` before writing new code so you don't fall behind:

```
git checkout main
git pull origin main
git checkout your-branch-name
git merge main


```

## 4. Mandatory Pre-Commit Checklist (Do This BEFORE Every Commit!)

Never commit broken or messy code. Run through these **6 checks** every time before running `git commit`:

### Check 1: Verify Package & Class Naming

* Confirm the top line of every entity matches our exact package name (case-sensitive!):

  ```
  package com.cituccs.studyflow.Entity;
  
  
  ```

* Confirm your file name matches the `public class` name (e.g., `TimeBlock.java` $\rightarrow$ `public class TimeBlock`).

### Check 2: Check Your Code Compiles with Zero Red Errors

* Open your IDE (IntelliJ / VS Code / Eclipse) and verify there are **no red squiggly lines** or missing imports.

* Run a quick Maven build in the terminal to be 100% sure:

  ```
  ./mvnw clean compile
  
  
  ```

  *(On Windows Command Prompt/PowerShell, use `mvnw.cmd clean compile`.)*

* **Do NOT commit** if `BUILD FAILURE` appears.

### Check 3: Protect `application.properties` & Secrets

* Never commit your personal MySQL password or API keys if they differ from the team's template, or keep `application.properties` clean:

  ```
  spring.datasource.url=jdbc:mysql://localhost:3306/studyflow_db
  spring.datasource.username=root
  spring.datasource.password=
  spring.jpa.hibernate.ddl-auto=update
  
  
  ```

* Make sure `.gitignore` ignores `/target/`, `.idea/`, `.vscode/`, and `*.log` so junk IDE build files aren't uploaded to GitHub.

### Check 4: Check What Files You Changed (`git status` & `git diff`)

* Run:

  ```
  git status
  
  
  ```

* Look at the list of modified/untracked files. Make sure you are **only** staging files that belong to your assigned module!

### Check 5: Remove Unused Imports & Format Code

* In IntelliJ: press `Ctrl + Alt + O` (Optimize Imports) and `Ctrl + Alt + L` (Reformat Code).

* In VS Code: press `Shift + Alt + O` and `Shift + Alt + F`.

### Check 6: Write a Clear Commit Message

Use the format `<type>: <short description of what you added/fixed>`:

* `feat: add TimeBlock entity with getters and setters`

* `feat: add BlockNote and Reminder JPA entities`

* `fix: update schedule_id column annotation in SubmittedSchedule`

## 5. Step-by-Step: Committing & Pushing Your Code

Once all 6 pre-commit checks pass, run these commands in order:

```
# 1. Stage your specific files (safer than "git add .")
git add src/main/java/com/cituccs/sims/Entity/TimeBlock.java

# 2. Commit with a clear message
git commit -m "feat: add TimeBlock entity with getters and setters"

# 3. Push your branch to GitHub
git push -u origin your-branch-name


```

## 6. How to Merge Everyone's Code Safely (Pull Request)

When your module is ready to combine with the team:

1. Go to our repository on **GitHub.com**.

2. Click **"Compare & pull request"** next to your pushed branch (`feature/...` $\rightarrow$ `main`).

3. Add a short summary of what entities/endpoints you added.

4. Ask one teammate to review the **"Files changed"** tab to verify no accidental edits were made to shared files.

5. Click **"Merge pull request"** $\rightarrow$ **"Confirm merge"**.

6. Once merged, every teammate pulls the updated `main` branch onto their laptop (`git checkout main && git pull origin main`) to test the combined Spring Boot project and generate the complete ERD in MySQL Workbench.

## 7. Quick Troubleshooting Commands

| Problem | Command to Fix It | 
| ----- | ----- | 
| **"I accidentally edited `main` instead of my branch!"** | `git checkout -b feature/my-branch` (moves your uncommitted changes onto a new branch safely). | 
| **"I staged the wrong file with `git add`!"** | `git reset HEAD path/to/file` (unstages the file without deleting your code). | 
| **"I want to see what branch I'm currently on."** | `git branch` (the branch with `*` is your active branch). | 
| **"Git refuses to push because remote has new commits."** | `git pull --rebase origin your-branch-name` then `git push`. | 
