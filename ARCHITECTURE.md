# StudyFlow Architecture

Reference snapshot of StudyFlow's current architecture, verified directly from the codebase. Read this document before planning or implementing any new feature, refactor, or schema change.

## 1. System Overview & Tech Stack

- **Frontend (`frontend/`):** React `19.3.1`, Vite `8.4.0`, installable PWA (`frontend/public/manifest.webmanifest`, `frontend/public/sw.js`), plain CSS stylesheets (`App.css`, `index.css`, `grid.css`, `import.css`, `extras.css`, `notifications.css`, `alarm.css`, `pomodoro.css`). **No `react-router-dom`.**
- **Backend (`src/`):** Spring Boot `4.2.0`, Java `27`, Maven (`pom.xml`), Spring Web MVC, Spring Security (stateless HS256 JWT + BCrypt), Spring Data JPA, MySQL (`mysql-connector-j`), `nl.martijndwars:web-push` `5.1.2`.
- **API Routing:**
  - Development: Vite proxies `/api` to `http://localhost:8080` (`frontend/vite.config.js`).
  - Production: `frontend/src/api/client.js` prefixes requests with `VITE_API_URL`.
- **External Integrations:**
  - **Gemini REST API** (`GeminiOcrService`): configured via `AI_PROVIDER=gemini|mock`, `GEMINI_API_KEY`, and `GEMINI_MODEL` (default `gemini-3.5-flash-lite`).
  - **Web Push / VAPID** (`WebPushService`): configured via `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, and `VAPID_SUBJECT`.
  - **Transactional Email** (`EmailService`): configured via `MAIL_PROVIDER=console|resend`, `RESEND_API_KEY`, and `MAIL_FROM` (sends 6-digit password reset codes; defaults to `console` locally).

```mermaid
flowchart LR
  UI["React 19 + Vite PWA<br/>(frontend/)"] -->|"/api (Vite proxy or VITE_API_URL)"| API["Spring Boot 4.2 REST API<br/>(Controllers -> Services)"]
  API --> DB[("MySQL<br/>(JPA / Hibernate)")]
  API --> GEM["Gemini REST API<br/>(Schedule OCR)"]
  API --> PUSH["Web Push / VAPID<br/>(Browser Push Services)"]
  PUSH --> SW["Service Worker<br/>(public/sw.js)"]
  SW --> UI
```

## 2. Database Schema & Entity Relationships

Hibernate manages schema updates with `spring.jpa.hibernate.ddl-auto=update`.

| Entity / Table | Primary Key | Key Columns | Notes |
| :--- | :--- | :--- | :--- |
| `User` (`user`) | `userID` | `email` (unique), `passwordHash` (`WRITE_ONLY`), `fullName`, `googleSub` (`@JsonIgnore`, unique), `authProvider` (`LOCAL`/`GOOGLE`/`BOTH`), `emailVerified` | `@OneToMany schedules` (cascade all, orphan removal); Google-only accounts store an unusable sentinel in `passwordHash` and linking wipes unverified local passwords to prevent pre-account takeover |
| `Schedule` (`schedule`) | `scheduleID` | `user_id` (FK), `title`, `isActive`, `createdAt` | Only one schedule is active per user at a time |
| `TimeBlock` (`time_block`) | `blockID` | `schedule_id` (plain `int`, indexed), `blockType`, `courseCode`, `title`, `dayOfWeek` (`MON`–`SUN`), `startTime`, `endTime`, `roomLocation`, `priorityLevel` (`HIGH`/`MED`/`LOW`/`NONE`), `colorHex`, `isVerified` | **Recurring weekly template** — no calendar dates, no block-level completion flag, no session history table |
| `BlockNote` (`block_note`) | `noteID` | `block_id` (plain `int`, indexed), `content`, `isCompleted` | Per-block checklist items |
| `Reminder` (`reminder`) | `reminderID` | `block_id` (plain `int`, indexed), `offsetMinutes`, `anchor` (`START`/`END`), `isSent`, `lastTriggeredForDate`, `lastTriggeredAt` | Unique on `(block_id, offset_minutes, anchor)`; tracks last sent occurrence date to prevent duplicate pushes |
| `SubmittedSchedule` (`submitted_schedule`) | `submissionID` | `schedule_id` (plain `int`, indexed), `inputFormat`, `filePathOrText` (`TEXT`), `rawAiJson` (`MEDIUMTEXT`), `parsingStatus`, `errorMessage`, `submittedAt`, `@Transient parsedBlocks` | Stores OCR import history; `parsedBlocks` is repopulated from `rawAiJson` |
| `PushSubscription` (`push_subscription`) | `subscriptionID` | `user_id` (plain `int`), `endpoint`, `endpoint_hash` (SHA-256 unique), `p256dh`, `auth`, `timezone`, `user_agent`, `created_at`, `updated_at` | Indexed on `user_id`; `endpoint_hash` keeps uniqueness within MySQL key limits |
| `PasswordResetToken` (`password_reset_token`) | `tokenID` | `user_id` (plain `int`), `code_hash` (SHA-256), `expires_at`, `used_at`, `attempt_count`, `created_at` | Single-use 15-minute reset codes; max 5 failed attempts before lockout |

> **Cascade Deletes:** Because child entities store plain `int` foreign IDs (`schedule_id`, `block_id`) instead of JPA `@ManyToOne` mappings, `ScheduleService.deleteSchedule()` and `TimeBlockService.deleteBlock()` manually cascade-delete child rows inside `@Transactional` methods.

## 3. Backend Architecture & Endpoints

Package root: `com.cituccs.studyflow` (`Controller/`, `Service/`, `Repository/`, `Entity/`, `DTO/`, `Security/`).

### REST API Map

| Controller | Method & Path | Purpose |
| :--- | :--- | :--- |
| `HealthController` | `GET /`, `GET /api/health` | Service health check (public) |
| `UserController` | `POST /api/users/register` | Register a new student account (BCrypt hash + returns `{ token, user }`) |
| `UserController` | `POST /api/users/login` | Sign in with email and `password` (alias `passwordHash`); returns `{ token, user }` |
| `UserController` | `POST /api/users/google` | Verify Google Sign-In (`credential` ID token or `accessToken`), auto-link/create user, return `{ token, user }` |
| `UserController` | `POST /api/users/forgot-password` | Request a 6-digit password reset code (rate-limited, anti-enumeration) |
| `UserController` | `POST /api/users/reset-password` | Verify 6-digit reset code and update password with BCrypt (rate-limited) |
| `UserController` | `GET /api/users/me` | Verify active JWT and return the authenticated user (`401` if invalid/deleted) |
| `ScheduleController` | `POST /api/users/{userId}/schedules` | Create a new schedule and set it active |
| `ScheduleController` | `GET /api/users/{userId}/schedules` | List schedules for a user |
| `ScheduleController` | `PUT /api/schedules/{scheduleId}/activate` | Switch active schedule for the owner |
| `ScheduleController` | `DELETE /api/schedules/{scheduleId}` | Delete schedule + blocks, notes, reminders, submissions |
| `TimeBlockController` | `GET /api/schedules/{scheduleId}/blocks` | List all time blocks in a schedule |
| `TimeBlockController` | `POST /api/blocks` | Create block + seed default reminders |
| `TimeBlockController` | `PUT /api/blocks/{blockId}` | Update block (resets reminder triggers if day/time changes) |
| `TimeBlockController` | `PUT /api/blocks/{blockId}/verify` | Mark an imported block as verified |
| `TimeBlockController` | `GET /api/blocks/{blockId}/recovery-slots` | Suggest top 3 conflict-free weekly slots (`?fromDay=...&fromTime=...`) |
| `TimeBlockController` | `DELETE /api/blocks/{blockId}` | Delete block + child notes and reminders |
| `TimeBlockController` | `GET /api/blocks/{blockId}/notes` | List checklist notes for a block |
| `TimeBlockController` | `POST /api/blocks/{blockId}/notes` | Add a checklist note |
| `TimeBlockController` | `PUT /api/notes/{noteId}/toggle` | Toggle a checklist note's completion |
| `TimeBlockController` | `DELETE /api/notes/{noteId}` | Delete a checklist note |
| `TimeBlockController` | `GET /api/schedules/{scheduleId}/reminders` | List all reminders in a schedule |
| `TimeBlockController` | `GET /api/blocks/{blockId}/reminders` | List reminders for a block |
| `TimeBlockController` | `POST /api/blocks/{blockId}/reminders` | Add a reminder (deduplicates identical offset + anchor) |
| `TimeBlockController` | `PUT /api/reminders/{reminderId}` | Update offset/anchor (resets trigger state on change) |
| `TimeBlockController` | `DELETE /api/reminders/{reminderId}` | Delete a reminder |
| `SubmittedScheduleController` | `POST /api/schedules/{scheduleId}/submit` | Parse pasted schedule text (`?replaceExisting=true\|false&previewOnly=false\|true`) |
| `SubmittedScheduleController` | `POST /api/schedules/{scheduleId}/submit/upload` | Parse uploaded image/PDF/TXT/CSV (`?replaceExisting=true\|false&previewOnly=false\|true`) |
| `SubmittedScheduleController` | `POST /api/schedules/{scheduleId}/import/confirm` | Atomically confirm reviewed AI-imported blocks (`{ replaceExisting, blocks }`), marking them verified and seeding default reminders |
| `SubmittedScheduleController` | `GET /api/schedules/{scheduleId}/submissions` | List past OCR submissions with repopulated `parsedBlocks` |
| `PushSubscriptionController` | `GET /api/push/vapid-public-key` | Return VAPID public key / config status |
| `PushSubscriptionController` | `POST /api/users/{userId}/push-subscriptions` | Register or update a device push subscription |
| `PushSubscriptionController` | `DELETE /api/users/{userId}/push-subscriptions` | Remove a device push subscription |
| `PushSubscriptionController` | `POST /api/users/{userId}/push-subscriptions/test` | Send a test push notification |
| `PushSubscriptionController` | `POST /api/internal/reminders/dispatch` | Token-protected manual trigger (`X-Dispatch-Token`) |

### Key Backend Workflows

1. **AI/OCR Schedule Import Pipeline:**
   - `SubmittedScheduleController` → `SubmittedScheduleService` → `GeminiOcrService` → `ScheduleParserHelper`.
   - `ImportVerify` passes `previewOnly=true` during Step 1 so parsing never deletes or mutates existing `TimeBlock` rows before user confirmation; Step 2 calls `POST /api/schedules/{scheduleId}/import/confirm` to atomically persist verified blocks (`isVerified = true`) and seed default reminders via `ReminderService.createDefaultRemindersForBlocks()`.
   - When `replaceExisting=true` (either on confirm or legacy non-preview `/submit`), only existing `CLASS` blocks (and their notes/reminders) are deleted; manual `STUDY` and personal blocks are preserved.
   - `ScheduleParserHelper` expands compound day formats (`MWF`, `TTh`, etc.), validates `startTime < endTime`, deduplicates entries, and returns `422` from the controller if parsing status is `FAILED`.
2. **Reminder & Web Push Engine:**
   - `ReminderService` seeds 3 default reminders per new block: `5m` before `START`, `0m` at `START`, and `0m` at `END`, and backfills missing `START`/`END` reminders on `ApplicationReadyEvent`.
   - `TimeBlockService.updateBlock()` detects `dayOfWeek`, `startTime`, or `endTime` changes and automatically calls `reminderService.resetTriggersForBlock(blockId)` so rescheduled blocks re-arm their alerts.
   - `ReminderDispatchScheduler` runs every 60 seconds (`@Scheduled(fixedRate = 60_000)`), resolves each user's timezone from `PushSubscription`, checks a 5-minute grace window (`[triggerAt, triggerAt + 5m)`), supports both `START` and `END` anchors, includes `userId` in Web Push payloads so clients can reject stale cross-account deliveries, and uses atomic DB claim/release (`claimOccurrence`, `markOccurrenceSent`, `releaseOccurrenceClaim`) to prevent duplicate deliveries.

## 4. Frontend Architecture & State Flow

Source root: `frontend/src/` (`api/`, `components/`, `context/`, `hooks/`, `lib/`, `pages/`).

### Provider Tree (`App.jsx`)

When signed in, `App.jsx` mounts:
`AuthProvider` → `ScheduleProvider (key={user.userID})` → `NotificationProvider` → `PomodoroProvider` → `Shell`.

### Navigation & Major Components

- **State-driven UI (no router):** `importing` state toggles `ImportVerify` vs. `DashboardPage` (which mounts `WeeklyGrid` with `key={activeSchedule.scheduleID}`).
- **`WeeklyGrid.jsx`:** Switches between `day`, `week`, and `list` views, filters by block type, renders `<CapacityMeter blocks={blocks} />` above the grid using the unfiltered week, groups short/off-hour blocks into the Quick strip, opens `BlockDialog` on click, and wires `RecoveryDialog` from both `BlockDialog` and `PomodoroContext`.
- **`CapacityMeter.jsx`:** Displays live weekly planned study hours vs. priority-weighted recommended study target and realistic free waking capacity (60% of free hours after merging overlapping fixed blocks), a target marker on the progress bar, a Mon–Sun open-time breakdown strip (`dailyFree`), and `underplanned` / `healthy` / `tight` / `overloaded` states.
- **`RecoveryDialog.jsx`:** Calls `GET /api/blocks/{blockId}/recovery-slots` and lets the student move a missed weekly `STUDY` block to one of the top 3 conflict-free slots via `PUT /api/blocks/{blockId}`.
- **Global overlays:** `BlockDialog`, `NotificationDialog`, `NotificationToast`, and `PomodoroTimer` (with Focus Mode overlay, `lite-20` preset, and Post-Session Check-In).

### Hooks & Pure Utility Modules

- **`hooks/useBlocks.js`:** Fetches, adds, edits, and deletes `TimeBlock` rows for the active schedule.
- **`hooks/useBlockExtras.js`:** Loads and saves checklist notes and reminders inside `BlockDialog` (uses `Promise.allSettled` for safe partial-save retries).
- **`hooks/useDialogFocus.js`:** Traps `Tab` / `Shift+Tab` inside open modal dialogs and restores focus to the opener on close.
- **`lib/blockUtils.js`:** Grid constants (`START_HOUR = 7`, `END_HOUR = 22`, `HOUR_PX = 56`, `MIN_BLOCK_PX = 24`, `QUICK_MAX_MINUTES = 30`, `WAKING_HOURS_PER_DAY = 16`, `DAY_WAKING_MINUTES = 960`, `MOST_FREE_TOLERANCE_MINUTES = 60`, `WEEKLY_WAKING_MINUTES = 6720`, `REALISTIC_STUDY_RATIO = 0.6`, `STUDY_MULTIPLIER_BY_PRIORITY`), time helpers (`toMinutes`, `formatTime`, `formatHours`, `formatDuration`, `minutesToInput`), `isQuickBlock()`, `splitQuickBlocks()`, `gridBounds()`, `layoutDay()` (side-by-side lane placement for overlapping blocks), `normalizeBlockType()` (handles `PERS` + `PERSONAL`), `mergeIntervals()`, `getStudyMultiplier()`, `getMostFreeDays()`, and `computeWeeklyCapacity()` (recommended study target, study gap, `underplanned` status, and `dailyFree` breakdown).
- **`lib/pomodoro.js`:** Pure timer math with `PRESETS` (`25-5`, `45-10`, and `lite-20`), `buildPlan()`, `createSession()`, timestamp-based `getProgress()`, `canFinishEarly()`, and `formatChecklistRecap()`.
- **`lib/notifications.js` & `lib/soundAlert.js`:** Browser notification/Web Push subscription helpers and Web Audio chimes/alarm loops.
- **`lib/googleAuth.js`:** Google Identity Services (GIS) helper (`isGoogleSignInConfigured()`, `signInWithGooglePopup()`, `renderOfficialGoogleButton()`) configured via `VITE_GOOGLE_CLIENT_ID`.

### Client-Side Alerts & Storage

- **`NotificationContext.jsx`:** Polls active schedule blocks + reminders every 10s (`POLL_INTERVAL_MS = 10_000`), deduplicates via `sessionStorage`, drops and unsubscribes stale Service Worker `REMINDER_PUSH` messages whose `userId` does not match the active user, shows `CLASS` `END` reminders as silent pop-up notifications (toast + silent OS notification) without ringing or chimes, plays persistent sticky alarm loops for `CLASS` `START` and non-class exact start/end alerts (`offsetMinutes === 0`), and fetches a checklist recap for `END` alarms. `AuthContext.jsx` syncs logout and account switches across open tabs/PWA windows via the `storage` event and clears any leftover local `PushManager` subscription when signed out.
- **Browser Storage Keys:**
  - `localStorage['studyflow.token']` — stateless HS256 JWT sent as `Authorization: Bearer <token>` by `api/client.js`.
  - `localStorage['studyflow.user']` — signed-in user object (validated on mount via `GET /api/users/me`).
  - `localStorage['studyflow.theme']` — preferred UI theme (`light` or `dark`).
  - `localStorage['studyflow.gridView']` — preferred dashboard view (`day`, `week`, or `list`).
  - `localStorage['studyflow.pomodoroSession']` — active Pomodoro session state tagged with `ownerUserId` (cleared on logout).
  - `localStorage['studyflow.pomodoroPreset']` — chosen Pomodoro preset key.
  - `localStorage['studyflow.pushAutoEnable.<userId>']` — per-user device preference (`'true'`/`'false'`) so logout safely unsubscribes the browser while logging back in automatically re-subscribes when browser permission is already granted.
  - `sessionStorage['studyflow.firedReminders']` — fired reminder dedupe keys (48h cutoff, cleared on logout).

## 5. Known Architectural Constraints & Quirks

1. **Recurring weekly template, not dated events:** `TimeBlock` stores `dayOfWeek` + `startTime`/`endTime` with no calendar date or completion status. Moving a block permanently changes every future week; tracking per-week completion or streaks requires either `(blockId, weekKey)` client storage or a new `study_session_log` table.
2. **`PERSONAL` vs. `PERS` block type mismatch:** Frontend `blockUtils.js` uses `'PERSONAL'`, while backend `ScheduleParserHelper` and `GeminiOcrService` normalize it to `'PERS'`. New logic that inspects block types (filtering, capacity math, conflict scanning) must handle both—or treat any non-`STUDY` block as fixed/busy.
3. **No backend overlap/conflict validation:** `TimeBlockService` only checks `startTime < endTime`. Overlapping blocks are allowed and rendered side-by-side by `layoutDay()`.
4. **`isQuickBlock()` trap:** Non-class blocks `<= 30 min` or outside `7:00 AM–10:00 PM` are moved off the main grid into the top Quick strip. Do not shorten a block's saved `endTime` in MySQL for temporary "lite" sessions.
5. **Existing Pomodoro & checklist engine:** `PomodoroContext` + `PomodoroTimer` already provide block-linked timers, live checklist toggling, and early finish. Extend this system rather than adding a second timer or installing React Router.
6. **Current auth/CORS & schema baseline:** Spring Security enforces stateless HS256 JWT auth (`SecurityConfig`, `JwtService`, `JwtAuthFilter`) configured via `JWT_SECRET` and `JWT_EXPIRATION_HOURS` (fail-fast under `SPRING_PROFILES_ACTIVE=prod` along with `MAIL_PROVIDER=resend`), `server.forward-headers-strategy=native` for proxy-safe IP/HSTS handling, bounded sliding-window rate limiting (`RateLimitFilter`: `RATE_LIMIT_AUTH_PER_MINUTE`, `RATE_LIMIT_OCR_PER_MINUTE`), `UserService` hashes passwords with `BCryptPasswordEncoder` (legacy plaintext upgrade disabled by default via `ALLOW_LEGACY_PLAINTEXT=false`), controllers bind explicit Request DTOs and verify ownership via `OwnershipService` (`403` on cross-user access), `WebPushService` enforces a push-provider host allowlist + private-IP SSRF guard with `WRITE_ONLY` push keys, `SubmittedScheduleService` validates upload magic bytes & text length (20,000 chars), CORS is centralized via `CORS_ALLOWED_ORIGINS`, security headers & CSP are configured on both backend (`SecurityConfig`) and frontend (`frontend/vercel.json`), `Dockerfile` runs as a non-root `studyflow` user, and JPA still uses `ddl-auto=update` (no Flyway/Liquibase migrations yet).

## 6. Pre-Feature Planning Checklist

Before designing or coding a new feature in StudyFlow, check:
1. Does it mutate the **recurring weekly `TimeBlock` template**, or does it need **per-date/per-week history**?
2. Does it handle both **`PERS` and `PERSONAL`** block types (or treat all non-`STUDY` blocks consistently)?
3. Can it reuse **`PomodoroContext`**, **`lib/pomodoro.js`**, **`lib/blockUtils.js`**, or **`TimeBlockService.updateBlock()`** (automatic reminder reset) instead of duplicating logic?
4. Will changing a block's duration accidentally trigger **`isQuickBlock()`** or affect **existing reminders**?
5. Does it genuinely need a new library or route, or does it fit StudyFlow's **state-driven view architecture**?
