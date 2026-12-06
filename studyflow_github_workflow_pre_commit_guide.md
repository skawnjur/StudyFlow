# StudyFlow — Beginner-Friendly Git & GitHub Guide

Welcome! This guide is written for beginners so our 3-person **StudyFlow** team (`com.cituccs.studyflow`) can work safely on GitHub without losing code or overwriting a teammate's files.

---

## Think of Git Like Shipping a Package

| Step | Real-Life Analogy | Git Command |
| :--- | :--- | :--- |
| **1. Check** | Look at what items are on your desk | `git status` |
| **2. Stage** | Put only *your* items into the shipping box | `git add <file>` |
| **3. Unstage** | Take an item back out of the box *(doesn't delete it!)* | `git restore --staged <file>` |
| **4. Commit** | Tape the box shut and write a label on it | `git commit -m "message"` |
| **5. Push** | Mail the box to GitHub | `git push` |
| **6. Pull** | Receive new boxes your teammates sent to GitHub | `git pull` |

---

## 1. Team Branches & Who Owns What

Each teammate works on their **own branch** and only stages/commits their **own files**:

| Member | Branch Name | Assigned Files (`com.cituccs.studyflow`) |
| :--- | :--- | :--- |
| **Member 1 (Dave)** | `feature/user-schedule` | `User`, `Schedule` (Entity, Repository, Controller) |
| **Member 2** | `feature/ocr-timeblock` | `SubmittedSchedule`, `TimeBlock` (Entity, Repository, Controller) |
| **Member 3** | `feature/notes-reminders` | `BlockNote`, `Reminder` (Entity, Repository, Controller) |

> **Golden Rule:** Never push directly to `main`. Always work on your own `feature/...` branch and merge through a Pull Request on GitHub.

---

## 2. First-Time Setup (Only Do Once)

1. **Download (clone) the project from GitHub:**
   ```powershell
   git clone https://github.com/skawnjur/StudyFlow.git
   cd StudyFlow
   ```

2. **Set your name and email** (so GitHub knows who made each commit):
   ```powershell
   git config user.name "Your Full Name"
   git config user.email "your-github-email@example.com"
   ```

3. **Create and switch to your branch:**
   ```powershell
   git switch -c feature/ocr-timeblock
   ```
   *(Replace `feature/ocr-timeblock` with your own branch from the table above. `-c` means **create** a new branch.)*

---

## 3. Everyday Routine: Before You Start Coding

Before writing new code, grab the latest updates from `main` so your branch stays up to date:

```powershell
git switch main
git pull
git switch feature/ocr-timeblock
git merge main
```
*(Replace `feature/ocr-timeblock` with your own branch name.)*

---

## 4. Quick Check Before Committing (5 Simple Checks)

Before you save a commit, double-check these 5 things:

1. **Check your branch:** Run `git branch` — make sure the `*` is next to **your** `feature/...` branch, not `main`.
2. **Check it compiles:** Make sure there are no red errors in IntelliJ / VS Code, or run:
   ```powershell
   .\mvnw.cmd clean compile
   ```
   Do **not** commit if it says `BUILD FAILURE`.
3. **Check package & file names:** Make sure your Java files start with the right package (e.g., `package com.cituccs.studyflow.Entity;`) and match the class name.
4. **Don't commit secrets or junk files:** Avoid committing personal passwords in `application.properties` or build folders like `target/`.
5. **Check `git status`:** Make sure **only your own files** are staged (green).

---

## 5. How to Stage, Commit, and Push (Step by Step)

### Step 1: See what changed
```powershell
git status
```
- **Green files** = staged (will be included in your commit).
- **Red files** = unstaged (will NOT be included yet).

### Step 2: Stage ONLY your files
> **Tip:** Avoid `git add .` because it grabs *every* file in the folder (including teammates' files). Instead, add specific files:

```powershell
git add src/main/java/com/cituccs/studyflow/Entity/SubmittedSchedule.java
git add src/main/java/com/cituccs/studyflow/Entity/TimeBlock.java
```

*(If you edited a file after staging it, just run `git add <file>` again to update it.)*

### Step 3: Accidentally staged the wrong file? Unstage it!
```powershell
git restore --staged path/to/wrong-file.java
```
This only removes it from the staging box — **your code is NOT deleted**.

### Step 4: Commit with a clear short message
Use a simple prefix like `feat:` (new feature), `fix:` (bug fix), or `test:` (Postman/tests):
```powershell
git commit -m "feat: add SubmittedSchedule and TimeBlock endpoints"
```

### Step 5: Push your branch to GitHub
- **First time pushing a new branch:**
  ```powershell
  git push -u origin feature/ocr-timeblock
  ```
- **Every push after that on the same branch:**
  ```powershell
  git push
  ```

---

## 6. Merging Your Branch Into `main` (Pull Request)

When your feature is tested and ready to share with the team:

1. Open our repository on **GitHub.com**.
2. Click **"Compare & pull request"** next to your branch (`feature/...` -> `main`).
3. Write a short summary of what you added or fixed.
4. Click **"Files changed"** to double-check that you didn't accidentally edit a teammate's file.
5. Have a teammate review it, then click **"Merge pull request"** -> **"Confirm merge"**.
6. Tell your teammates so they can update their local `main` (`git switch main` then `git pull`).

---

## 7. Beginner Cheat Sheet ("Help! How Do I...?")

| What You Want To Do | Easy Command |
| :--- | :--- |
| See which branch I'm on (`*`) | `git branch` |
| See staged (green) vs unstaged (red) files | `git status` |
| Create a new branch and switch to it | `git switch -c feature/branch-name` |
| Switch to a branch that already exists | `git switch feature/branch-name` |
| Stage one specific file | `git add path/to/file` |
| Unstage a file *(keeps your code safe)* | `git restore --staged path/to/file` |
| Unstage an entire folder *(e.g. `frontend`)* | `git restore --staged frontend` |
| Save your staged files as a commit | `git commit -m "feat: short description"` |
| Push a brand-new branch to GitHub | `git push -u origin feature/branch-name` |
| Push again on an already-pushed branch | `git push` |
| I edited files on `main` by mistake! | `git switch -c feature/my-branch` *(safely moves uncommitted changes to a new branch)* |
| Git says my branch is behind GitHub when pushing | `git pull --rebase` then `git push` |
