# SpendWise

SpendWise is an Android Kotlin MVP for tracking a budget cycle and calculating a daily safe-to-spend allowance.

## Current MVP

- Monthly budget initialized at PHP 30,000
- Expense entry
- Income entry with a 10% emergency-fund allocation
- Live remaining balance
- Safe-to-spend-today calculation
- Low-balance warning
- Local persistence through `SharedPreferences`
- Full user-scoped transaction history, cached locally and refreshed from Supabase
- Configurable, user-scoped emergency-fund milestones (default PHP 10,000 and PHP 20,000)

## Open the project

1. Open this folder in Android Studio Ladybug or newer.
2. Allow Android Studio to sync the Gradle project.
3. Run the `app` configuration on an Android emulator or device.

The project currently does not include a Gradle wrapper. Android Studio can generate or download the configured Gradle distribution during sync.

## Calculation

```text
remaining balance =
    budget
  + income added to spending
  - expenses
  - emergency-fund allocations

safe to spend today =
    max(0, remaining balance / remaining days)
```

All values are stored as integer cents in the ViewModel and persistence layer to avoid floating-point money calculations.

Budget-cycle dates are calendar dates in the fixed `Asia/Manila` timezone, independent of the device timezone. The Material date picker represents selected dates as UTC-midnight timestamps; the app converts those timestamps in UTC to avoid shifting the selected day. Cycle start and end dates are both inclusive, so selecting the same start and end date creates a valid one-day cycle.

## Next milestones

1. Add a first-run setup screen for daily, weekly, and monthly cycles.
2. Replace the summary totals with Room entities for transaction history.
3. Add configurable emergency-fund allocation rules.
4. Add cycle reports and notification scheduling.
5. Add a Spring Boot or Django API and synchronize local data.

## Supabase authentication setup

The Android app uses Supabase Auth for email/password sign-up and login. Keep the project URL and publishable key in the ignored `local.properties` file:

The app encrypts saved access and refresh tokens with an AES-GCM key held by
Android Keystore. Authentication preferences are excluded from cloud backup and
device transfer. Existing sessions in the former unencrypted preference file are
migrated on launch and then removed from that file.

```properties
SUPABASE_URL=https://your-project-ref.supabase.co
SUPABASE_ANON_KEY=your-publishable-key
```

The publishable/anon key is intended for client applications. Never put a Supabase service-role key in the Android project. Enable email authentication in Supabase under **Authentication > Providers > Email**.

For email confirmation to return to the Android app, add this exact value in Supabase under **Authentication > URL Configuration > Redirect URLs**:

```text
spendwise://auth/callback
```

The app sends this redirect when creating an account. If an older confirmation email points to an unreachable URL, create the account again or request a new confirmation email after adding the redirect URL. The old link cannot be changed by the app.

### Emulator certificate troubleshooting

If login shows `Chain validation failed`, do not disable HTTPS certificate validation. In the Android emulator:

1. Open **Settings > System > Date & time**.
2. Enable automatic date, time, and time zone.
3. In Android Studio **Device Manager**, open the emulator menu and choose **Cold Boot Now**.
4. Confirm the emulator can open `https://supabase.com` in its browser.
5. Run the app again.

This usually means the emulator clock or its trusted certificate store is stale. The Supabase endpoint was verified from the development machine over HTTPS.

## Supabase database tables

Run the SQL files in `supabase/migrations/` in numeric order in the Supabase **SQL Editor**. The migrations create:

- `profiles`
- `budget_cycles`
- `expenses`
- `income_transactions`
- `extra_budgets`
- `emergency_fund_transactions`
- `alerts`
- `cycle_reports`

Migration `003_emergency_fund_milestones.sql` adds the user's emergency-fund goals
to `budget_cycles`, with PHP 10,000 and PHP 20,000 defaults for existing and new cycles.

The migration also creates a profile automatically when a Supabase Auth user signs up and enables Row Level Security so users can access only their own records.
The initial schema can be rerun safely: it replaces its owner policies and adds missing ownership/date/allocation constraints. Existing records that violate the new constraints must be corrected before those constraints can be applied.

The app asks for the user's name during sign-up and sends it as `display_name` metadata. Login continues to use email and password.

### Financial data synchronization

After authentication, the Android app uses the Supabase REST API with the user's
access token. Row Level Security applies to every request. The following local
actions are persisted to the matching Supabase tables:

- Budget setup and edits -> `budget_cycles`
- Expenses -> `expenses`
- Added income -> `income_transactions`
- Extra budgets -> `extra_budgets`
- Automatic savings allocations -> `income_transactions`
- Manual savings contributions -> `emergency_fund_transactions`
- Emergency-fund milestones -> `budget_cycles.emergency_fund_milestones_cents`

The app keeps a user-scoped `SharedPreferences` cache and synchronizes it when the
authenticated shell opens or when **Sync with backend** is pressed. Existing data
from the previous single-user cache is migrated once to the first signed-in user.
Financial writes, resets, and refreshes are serialized. If a write response is
uncertain, the app records that reconciliation is required and refreshes Supabase
before accepting another write.
The Activity screen loads paginated transaction records for the signed-in user,
keeps a local history cache across restarts, and refreshes that cache during sync.
The old
`backend/` Spring Boot project is still an in-memory API prototype and is not the
source of truth for Supabase data.

Manual savings are available from the **Savings** tab. They reduce the available
budget balance and create a `CONTRIBUTION` transaction in the emergency fund.

Automatic savings allocations are recorded on their income transaction. Resetting
the current cycle atomically removes its expenses, income (including those
allocations), and extra budgets from Supabase; manual emergency-fund contributions
and the cycle's budget settings remain.

## QA / device verification

Run this checklist on an emulator or physical device using a test Supabase project:

- Apply `supabase/migrations/001_initial_schema.sql` and then
  `002_reset_current_cycle.sql` and `003_emergency_fund_milestones.sql` in numeric order.
  Back up production data and
  test the migration on staging first; correct any existing rows that violate
  the new constraints before applying. Confirm the reset RPC is installed.
- Add `spendwise://auth/callback` to Supabase's allowed redirect URLs. Sign up
  with email confirmation and test the callback with SpendWise already running
  (warm start) and after force-stopping/reopening it (cold start).
- Add PHP 10,000 income with the default 10% allocation; verify the emergency
  fund grows by PHP 1,000 and spendable balance by PHP 9,000. Add several
  transaction types, sync, restart, and verify Activity history persists in
  order. Sign in as a second test user and confirm histories remain separate.
- Submit blank, zero, malformed, and over-balance amounts and an invalid budget
  range. Confirm field errors appear and the relevant dialog stays open; verify
  a rejected budget save also leaves its dialog open.
- Set a cycle date, change the device timezone, and confirm cycle boundaries
  and `days remaining` still follow `Asia/Manila`.
- Let an access token expire and verify refresh succeeds; then sign out and
  confirm the session is cleared. Reset the active cycle and verify Supabase
  removes its expenses, income/automatic allocations, and extra budgets while
  preserving manual emergency-fund contributions and cycle settings.
