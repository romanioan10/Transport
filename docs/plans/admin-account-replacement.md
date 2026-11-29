# Local administrator replacement

User-authorized local account maintenance, 16 November 2026. No application or schema changes.

Reviewed plan:

1. Inspect current administrator records and the target email in the intended local database.
2. Create the requested replacement as an active administrator using the existing BCrypt encoder.
3. Verify login and administrator authorization through the running API before retiring the old administrator.
4. Use the application's account deletion endpoint, which disables the old account and preserves linked history.

Review adjustments: bootstrap is unsuitable because it skips existing administrators and requires a different password length. Existing password hashes cannot recover plaintext credentials. Do not hard-delete referenced accounts, expose hashes/tokens, alter other users, or change bootstrap configuration. Stop for clarification if multiple current administrators make the replacement target ambiguous.

Completed: the intended local database contained one active administrator and no account with the requested replacement email. Created the replacement using BCrypt. Login, `/users/me`, and administrator-only account lookup succeeded through the running API. Called the application DELETE endpoint for the former administrator and confirmed its status became DISABLED. A fresh replacement login and ACTIVE/ADMIN profile check passed afterward. Existing accounts and linked history were preserved. No application/schema changes or bootstrap changes were needed. Credentials, hashes, and tokens are intentionally omitted.
