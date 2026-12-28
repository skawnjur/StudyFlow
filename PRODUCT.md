# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

- **Primary users:** University students in general, starting with Philippine / CIT-U college students.
- **Situation & job:** Managing recurring weekly class timetables alongside self-directed study sessions and personal commitments across a semester or exam period, while keeping track of per-block tasks and arriving on time.

## Product Purpose

StudyFlow helps university students turn their class schedules into an actionable weekly plan with attached study blocks, to-do checklists, and reminder alerts so they can stay organized throughout a semester.

Success means students can get their classes into a timetable with minimal friction and rely on one focused workspace for daily and weekly execution.

## Positioning

A unified student workspace that brings weekly classes, study and personal time blocks, per-block checklists, and push reminders together in one focused app—rather than forcing students to juggle a generic calendar, separate to-do lists, and manual schedule entry.

## Operating Context

- **Devices & usage:** Responsive web application configured as an installable PWA (`frontend/public/manifest.webmanifest`, `frontend/public/sw.js`) for both desktop planning (Week / List views) and quick phone check-ins (Day view with bottom tab navigation).
- **Schedule inputs:** Students import class schedules from enrollment images (PNG, JPEG, WebP), documents (PDF, TXT, CSV), or pasted raw text, then verify and edit extracted entries before confirming them into the active schedule.
- **Notification environment:** Supports in-app reminder toasts, sound alerts, and background Web Push notifications (requires HTTPS or `localhost`, server VAPID keys, and Home Screen installation on iOS 16.4+ Safari).

## Capabilities and Constraints

- **Confirmed functionality in codebase:**
  - Account registration and login (student email and password).
  - Multiple schedules per account (e.g., regular semester vs. finals review) with a schedule switcher.
  - AI/OCR schedule import from image, PDF/doc, or raw text, followed by a human verification review step before saving blocks.
  - Monday–Sunday weekly timetable with Day, Week, and List views, category filtering (`CLASS`, `STUDY`, `PERSONAL`), quick blocks, priority tags (`HIGH`, `MED`, `LOW`), and color labels.
  - Per-block notes/to-do checklists (`BlockNote`) and configurable reminder alerts (`Reminder`).
- **Domain terminology:** Schedules, Time Blocks (`CLASS`, `STUDY`, `PERSONAL`), Priority (`HIGH`, `MED`, `LOW`), Verification Review, Checklists, and Reminders.
- **Technical context:** React + Vite frontend (`frontend/`) proxying `/api` to a Spring Boot + MySQL backend (`src/`).
- **Open / undecided constraints:** Long-term brand lock-in, single-user privacy exclusivity vs. future sharing features, and production hosting/deployment constraints are not yet formally locked in.

## Brand Commitments

- **Existing baseline in codebase (not yet confirmed as permanently locked):** Name **StudyFlow**, tagline *"Plan your week. Own your semester."*, privacy copy *"Built for university students. Your schedule stays private."*, and calendar icon assets (`frontend/src/components/Logo.jsx`, `frontend/public/favicon.svg`, `frontend/public/icon-192.png`, `frontend/public/icon-512.png`).

## Evidence on Hand

- Working frontend and backend implementation in this repository (`frontend/` and `src/`).
- Project planning document: `Task_team_game_plan.md`.
- API test suites: `Backend-tests.json`, `studyflow-tests.json`.
- **Absences (do not fabricate):** No published user testimonials, adoption metrics, pricing tiers, or live production case studies on hand.

## Product Principles

1. **One workspace for the student week:** Keep classes, study blocks, checklists, and reminders tightly connected around the timetable instead of scattering them across separate tools.
2. **Verify before committing:** Treat AI/OCR schedule extraction as an assistant—always let students review and correct parsed classes before adding them to their schedule.
3. **Ready on both laptop and phone:** Support full-week planning on desktop and fast daily check-ins plus timely alerts on mobile web / installed PWA.
4. **Stay grounded in real student routines:** Use familiar semester, course-code, room, and day-code conventions (`M W F`, `TTh`) without generic enterprise calendar bloat.

## Accessibility & Inclusion

- No formal WCAG compliance target is formally established yet.
- Existing UI uses semantic landmarks and ARIA roles (`main`, `role="dialog"`, `role="tablist"`, `role="alert"`), keyboard `Escape` dismissal on dialogs, and explicit fallback copy for iOS Home Screen / browser push limitations.
