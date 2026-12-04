# Asar staff Android — engineering preview

Separate Java APK for area owners and Jahadgars, package `app.asar.staff`, minimum Android 9/API 28, compile/target 36. Material 3, Shabnam, teal/mint and RTL resources reuse the patient app's visual style. The implemented workflows are listed below. Full website parity and physical-device acceptance remain to be verified before rollout.

## Build

Use JDK 21 (Android only; backend still uses JDK 11). The project's Gradle wrapper and repositories use the same free Myket mirror as the patient app. Point ignored `local.properties` at the SDK already installed for `android-patient`:

```sh
cd android-staff
printf 'sdk.dir=%s\n' "$(realpath ../android-patient/.tools/sdk)" > local.properties
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 \
GRADLE_USER_HOME="$(realpath ../android-patient/.tools/gradle-cache)" \
./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug \
-PapiBaseUrl=http://10.0.2.2:8080
```

Without `-PapiBaseUrl`, the origin is `https://asar.app`. Supply an origin without `/api`; debug supports HTTP, release requires HTTPS. APK: `app/build/outputs/apk/debug/app-debug.apk`. Do not test against real patient records before physical-device acceptance.

## Implemented and remaining coverage

| Workflow | Current status |
| --- | --- |
| Staff access | Raw-JWT login, encrypted session restoration/expiry, recovery, assigned and owned areas merged, area-scoped permissions |
| Patient reception | Paginated search, identity lookup, existing-patient attachment, new registration, demographic editing and reception/cancellation |
| Clinical work | Module tabs, searched/paginated queues, native scalar/group/list/checklist/table/repeated answers, metadata, primary/supplemental files, stored attachment retention, read-only linked results |
| Clinical drafts | Incomplete input autosave, account/origin isolation, persistent file drafts, original definition/answer baselines, explicit online submit |
| Dentistry | Adult/child chart, tooth/whole-mouth actions, action editing/deletion, consent, patient mobile consent provenance, camera/gallery drafts, image viewing/deletion, separate imaging-count entry and complete PDF |
| Pharmacy | Prescribing/dispensing, patient and pharmacy queues, deletion of own undelivered prescriptions, personal bookmarks with current-area stock matching and alternative-drug dispensing |
| Laboratory | Single/multi-test requests, personal reusable sets, review before applying, request/set deletion; results use ordinary dynamic laboratory forms |
| Education and insurance | Dedicated paginated duty lists/filters, training status/form/packages/referrals, insurance editor |
| Owners | Area geography/schedule/settings, colleagues and duties, module configuration, doctors/secretaries, lifecycle, reception toggle, attendance entrance/exit and time correction |
| Inventory and warehouses | Area stock/returns/consumption; delegated warehouse search/filters, typed create/edit/delete/archive, independent target-area selection, stock allocation/removal, Excel imports and drug exports |
| External referrals | Delegated-access check, independent target-area selection, paginated patients, tracking status, services, payments, call histories, deletion and Excel export |
| Notes and notifications | Personal note CRUD, own notification reading, owner notification CRUD |
| Reports | Staff history, dental monitoring by unique treated patients/clinician, area totals, patient/full area/module/drug/prescription workbooks, journey PDF and dental PDF |
| Profile | Identity, health/skills/emergency contacts, password, phone verification, profile photo drafts, group code and explicitly confirmed account removal |
| Downloads | Selected-patient snapshots, refresh/remove, shared-definition retention, image/report removal and asynchronous size/clear controls using cached byte-length metadata |
| Submission outcomes | Persist uncertain state before clinical/native/media/selection writes, block replay after lost responses/process death, retain conflicts; no automatic sending |

The APK is ready for device acceptance testing. Remaining verification includes physical camera/gallery/provider behavior, offline and process-recreation exercises on a phone, representative real module definitions in a non-production environment, and a final comparison of staff journeys with the website. ADB reported no connected device. The native screens have been reviewed using synthetic phone-width renders; those checks do not certify every device or form definition.

The backend must be rebuilt/restarted through the existing deployment procedure for the attachment-retention and ISO date-filter changes. No backend deployment was performed here. Staff signup, admin-only/group-only management, raw fingerprint capture, automatic offline submission and push notifications are outside this APK's approved staff scope.

## Verification

The latest verified build completed APK assembly, all **41 Android unit/Robolectric tests** (zero failures/errors/skips), and lint with **0 errors and 8 warnings**. Synthetic checks cover account isolation, cache cleanup without draft loss, files/multipart, repeated forms, owned-area discovery, Persian dates, dosage mapping, distinct patient/tooth drafts and uncertain submissions. The complete backend suite passed **510 tests**, including disposable MongoDB integration, existing-file retention, multipart imports and ISO date-filter binding. All reported failures/errors/skips were zero. Synthetic screen previews are generated under `app/build/reports/ui/`. There have been no live patient API calls or deployment.

## Data handling

`StaffRepository` caches successful reads. The existing form endpoint uses 400/404 for an unsaved form; that recognized blank state is stored as an empty form so it can also open offline. A network failure can fall back to encrypted cached content, but HTTP errors (including 401/403) cannot. Force-refresh reads fail visibly rather than report stale data as fresh. Namespaces include backend origin and staff ID. Drafts remain separate from cached reads; logout removes the session and indexed read cache, retaining encrypted drafts for the same staff account's later login. Device screenshots and backups are disabled. The staff app never enrolls patient biometric signing keys.

Clinical submission compares current definitions and saved answers with the draft baseline before sending. This detects prior changes but is not an atomic server compare-and-set: existing API concurrency behavior still applies. Dental writes additionally use the backend version checks. Unsupported form types disable submission to prevent losing unrendered data. Clinical inputs autosave incomplete drafts as they change; native editors retain incomplete values; consent uses the existing versioned dental endpoint. Unsupported input types still block clinical submission.

The backend adds opt-in attachment retention to the existing form DTO and typed PatientAnswer projection. References are scoped to the current registration/referral/submodule and a server-generated existing-file token; no client-supplied storage filename is trusted. Authorization runs before file writes. Legacy clients keep their existing behavior. No live API calls, migration, website changes or deployment were performed for the staff work.

Document downloads accept the configured API origin and the backend's explicit HTTPS `statics.asar.app/patients_docs/` and `/userPics/` paths. Staff bearer tokens are sent only to API paths on the configured origin; public files receive no token and redirects are not followed. Unsent imports, photos and clinical files stay encrypted in the account's draft namespace until explicit submission/discard.
