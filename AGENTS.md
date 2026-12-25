# StudyFlow Workspace Rules

Always follow these rules when working in the StudyFlow repository:

1. **Read architecture docs first:** Before planning, proposing, or implementing any new feature, bug fix, or refactor, read [`ARCHITECTURE.md`](ARCHITECTURE.md). Also read [`PRODUCT.md`](PRODUCT.md) when the task touches product behavior, UX, or feature prioritization.
2. **Respect the existing architecture and quirks:**
   - Reuse and extend existing systems (`PomodoroContext`, `lib/pomodoro.js`, `lib/blockUtils.js`, `TimeBlockService.updateBlock()` reminder reset) instead of duplicating them.
   - Keep StudyFlow's state-driven navigation; do not introduce `react-router-dom` or extra frameworks unless explicitly requested.
   - Remember `TimeBlock` is a **recurring weekly template** (no calendar dates or block-level completion flag), `PERS` (backend OCR) vs. `PERSONAL` (frontend UI) both exist, and `isQuickBlock()` moves non-class blocks `<= 30 min` or outside 7 AM–9 PM into the Quick strip.
   - Do not add backend conflict enforcement or overwrite saved `endTime` values without explicitly checking how it affects existing blocks and reminders.
3. **Keep `ARCHITECTURE.md` up to date:** Whenever a change adds or modifies database entities, API endpoints, React context providers, storage keys, or major workflows, update `ARCHITECTURE.md` in the same task (or ask the user to confirm updating it if answering a question first).
