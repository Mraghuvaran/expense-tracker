# Play Console artifacts — SMS access (Restricted permission group)

## Core-functionality declaration (copy/paste into Play Console)

- Permission: `RECEIVE_SMS`, `READ_SMS`
- Core feature: **Automatic bank-debit import.** The app's primary function is
  turning bank debit SMS into expense entries on-device. Manual entry exists
  only as a fallback.
- Why SMS is required: banks in our market send no consumer transaction API;
  SMS alerts are the only machine-readable spend record. Without SMS access
  the auto-capture feature (the app's reason to exist) cannot function.
- Scope minimization (what to tell the reviewer):
  - Receiver is gated on an explicit user toggle (`smsEnabled`).
  - Backfill only queries `content://sms/inbox` during a user-initiated scan.
  - `isBankSender()` allowlist skips personal chats; OTP/verification messages
    are excluded by skip-words AND never reach the AI path (`abstains()`).
  - Source bank SMS bodies (`smsBody`) are stored **locally on-device only**
    for deterministic in-place re-parsing and redacted review previews; they
    never leave the device. Classification confirmations/corrections are logged
    locally in `classification_feedback` for on-device accuracy metrics.
    WorkManager payloads and DB/prefs are excluded from auto-backup.
- Demo video: `declaration-demo.mp4` (this folder) — onboarding → SMS consent
  → inbox scan → imported entries on Home. Re-record on every release that
  touches onboarding, permissions, or the scan flow.

## Data Safety (answers for the form)

| Question | Answer |
|---|---|
| SMS collected? | Yes — bank senders only, user-initiated + consented receiver (on-device only) |
| Financial info? | Yes — derived transaction amounts/categories + local feedback log (on-device) |
| Location/contacts/photos? | No |
| Data shared with third parties? | No |
| Data uploaded anywhere? | No — on-device only. Sole network use: optional SHA-256-verified on-device decision model download (`THX-01 v2` ONNX / GGUF) from Hugging Face (user-initiated) |
| Encrypted in transit? | N/A (no app data leaves device); model download over HTTPS |
| Data deletion? | In-app: restore-overwrite, per-entry delete; uninstall wipes all |

## Pre-submission checklist
- [ ] Prominent disclosure shown BEFORE system permission dialog (in-app)
- [ ] Manual-entry path works with SMS denied (no dead ends)
- [ ] Demo video re-recorded against the submitted build
- [ ] Data Safety answers match this doc
- [ ] `backup_rules` / `data_extraction_rules` still exclude DB + WorkManager
- [ ] No PII in logcat (`merchantHash`/`amountBucket` only)
