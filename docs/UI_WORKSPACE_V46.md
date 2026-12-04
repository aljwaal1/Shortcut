# Shortcut workspace – engineering notes (0.9.14 / 46)

This revision preserves the application ID, all existing tool IDs, scheduling, routines, backup/restore, notification behavior, and the Android capture-consent flows. The original five internal ToolCatalog sections stay stable for old callers; the interactive directory classifies entries into six groups without duplicating IDs.

| Flow | Access after the redesign |
| --- | --- |
| First use | Home → single bilingual search, six groups, favorite or recent tools, latest activity |
| Tool directory | Tools → relevant group → existing specialized tool or full-screen guided task |
| Build workflows | Automation → Create → multi-step, scheduled app, scheduled message, or screenshot workflow |
| Manage workflows | Automation → My automations, templates, scheduled tasks, or execution history |
| System and help | Settings → Appearance & language, Capture & recording, Privacy & permissions, Data & backups, About |

Saved search results open a review or editor rather than triggering a job. History is still available from Settings, and backup continues to use the previous SAF verification and restore flow. The optional temporary-file cleanup is confirmed, case-specific, and limited to recognized old working files from the app cache.

PDF merging preserves selected input order. Compression is lossless optimization of eligible PDF streams and is reported as unchanged when there is no reduction. Bank reconciliation is a guided comparison and exportable report, not a workflow that writes entries back to the source records.

Focused coverage includes bilingual search, stable catalog coverage, old temporary files, automation navigation and action safety, and the Android UI for the translation, PDF and reconciliation workflows. Android instrumentation coverage must not be reported as executed unless a device/emulator test actually runs; compiling those tests is a different gate.
