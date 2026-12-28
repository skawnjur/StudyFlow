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

## Visual Direction & Design Constraints

- **Direction:** **Crisp Utility / Focused Instrument** (inspired by Linear and Notion Calendar)—sharp, ultra-minimal, high-contrast workspace built for speed and scannability.
- **Logo / brand mark:** Keep existing logo and icon assets as-is for now (do not redesign or replace them yet).
- **Layout density:** Compact-to-balanced vertical rhythm with tight, consistent spacing and hairline `1px` borders so the full `7:00 AM–9:00 PM` weekly timetable fits comfortably on desktop with minimal scrolling.
- **Color palette (neutral-first light mode; optional dark mode later):**
  - Canvas: `#FAFAFA` | Surface: `#FFFFFF` | Subtle surface: `#F4F4F5`
  - Borders: `#E4E4E7` (default), `#D4D4D8` (strong), `#EFEFF1` (gridlines)
  - Text: `#09090B` (primary), `#27272A` (secondary), `#71717A` (muted)
  - Brand accent: Crisp indigo `#4F46E5` (soft tint `#EEF2FF`) reserved for primary CTAs, active/selected states, today highlight, and live time indicator.
  - Block differentiation: Neutral-leaning cards with crisp thin left accent stripes and small tags (`CLASS` slate `#71717A` on `#FFFFFF`, `STUDY` indigo `#4F46E5` on `#F5F6FF`, `PERSONAL`/`PERS` amber `#D97706` on `#FFFFFF`).
  - Priority accents: Muted semantic colors (`HIGH` `#DC2626`, `MED` `#D97706`, `LOW` `#2563EB`) used sparingly as small dots or compact badges.
- **Typography:**
  - UI font: `Inter` (with clean system sans-serif fallback) and tight heading tracking (`-0.02em`).
  - Technical / numeric text: Monospace (`JetBrains Mono`, `Geist Mono`, or system mono fallback) for course codes, rooms, and timestamps; always use `tabular-nums` so times align cleanly.
- **Schedule & card style:**
  - Sharp, modest rounding (`6px` for buttons/blocks, `8px` for panels/cards), flat surfaces with no heavy drop shadows, and `1px` structural borders.
  - Keep timetable blocks uncluttered at a glance (title, course code, room, time) and use progressive disclosure—checklists, reminders, and edit controls stay inside `BlockDialog` / overlays.
  - Render `CapacityMeter` as a sleek horizontal telemetry strip with crisp numeric readouts and a target marker; keep the live current-time line clear and understated.
- **CSS / implementation constraint:** Apply these tokens by updating StudyFlow's existing plain CSS custom properties and stylesheets (`frontend/src/index.css`, `grid.css`, `extras.css`, `pomodoro.css`, etc.) without introducing a CSS framework or `react-router-dom`.

## Accessibility & Inclusion

- No formal WCAG compliance target is formally established yet.
- Existing UI uses semantic landmarks and ARIA roles (`main`, `role="dialog"`, `role="tablist"`, `role="alert"`), keyboard `Escape` dismissal on dialogs, and explicit fallback copy for iOS Home Screen / browser push limitations.
