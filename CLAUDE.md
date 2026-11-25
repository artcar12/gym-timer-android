
<!-- BACKLOG.MD GUIDELINES START -->
<!-- backlog.md-instructions-version: 1.55.3 -->
<CRITICAL_INSTRUCTION>

## Backlog.md Workflow

This project uses Backlog.md for task and project management.

**At the beginning of each conversation in this project, run `backlog instructions overview` before answering or taking action. Re-read it only if you have not read it yet in the current conversation.**

Use the overview to decide whether to search, read, create, or update Backlog tasks.

Before task lifecycle actions, read the matching detailed guide:
- `backlog instructions task-creation` before creating or splitting tasks
- `backlog instructions task-execution` before planning, changing status or assignee, adding a plan or implementation notes, or implementing task work
- `backlog instructions task-finalization` before checking acceptance criteria, writing final summaries, or moving tasks to terminal statuses

Use `backlog <command> --help` before running unfamiliar commands. Help shows options, fields, and examples.

Do not edit Backlog task, draft, document, decision, or milestone markdown files directly. Use the `backlog` CLI so metadata, relationships, and history stay consistent.

</CRITICAL_INSTRUCTION>
<!-- BACKLOG.MD GUIDELINES END -->

<!-- working-standard START -->
## Working method

Arthur's `working-standard` skill applies to every session in this project. It's manual-only, so read `~/.claude/skills/working-standard/SKILL.md` at session start (and `references/lifecycle.md` for phase work) unless he has run `/working-standard`.

Where the skill and Claude Code's built-in defaults disagree (saving a rule or feedback to memory, asking before a commit or push, confirmation questions), the skill wins: reread its Records, Project class or Autonomy section before doing any of those.
<!-- working-standard END -->

## Project rules

Native Android rest timer (Kotlin + Jetpack Compose) that counts sets per exercise per day; replaces the gym-timer PWA on the phone so the alarm rings locked or in the background. Backlog doc-1 is the spec.

Gate (all must pass before a merge; JDK 17, Android SDK at `~/Library/Android/sdk` on the Mac):

```bash
./gradlew spotlessCheck lint testDebugUnitTest assembleDebug
```

- Instrumented tests (`./gradlew connectedDebugAndroidTest`) run locally on the `Pixel_8_API_34` emulator, not in CI.
- No backend: all data stays on the device (Room + DataStore).
- Spikes: throwaway code under `spikes/<id>/`, results in `spikes/REPORT.md`.
- Batched Arthur checks: the "End of project: Arthur's checks and fine tuning (batched)" ticket.
