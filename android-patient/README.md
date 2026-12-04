# Asar Patient for Android

Native Java patient application (Android 9+), with Persian/RTL screens, the website's teal palette and bundled Shabnam font. Source is independent of the backend Maven build.

## Build on Linux

Use JDK 17 or newer (the workspace build uses the installed JDK 21). The backend still requires its existing JDK 11.

```sh
cd android-patient
bash setup-linux.sh
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export GRADLE_USER_HOME="$PWD/.tools/gradle-cache"
./gradlew --no-daemon :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The free Myket mirror supplies the SDK, Gradle and dependencies. Setup pins Linux command-line tools 23, Android platform 36 revision 2, build tools 36.0.0 and platform tools 37.0.3. SDK ZIPs are checked against the mirror catalog; independently compare upstream hashes before production use. Review Google's SDK license terms. SDK tools, downloads, configuration and build caches are ignored by Git. No DNS or system configuration is changed. Android Studio is optional.

APK: `app/build/outputs/apk/debug/app-debug.apk`. Install on a connected development phone using `.tools/sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk`. A physical strong-biometric device is required to validate signing; Robolectric checks do not replace this.

The API origin defaults to `https://asar.app`. Override it at build time with the Gradle property `apiBaseUrl` (origin only, without `/api/patient`). Debug builds permit local HTTP; release builds retain HTTPS-only networking.

```sh
# Android emulator: connect to the backend on the development computer.
./gradlew --no-daemon :app:assembleDebug -PapiBaseUrl=http://10.0.2.2:8080

# Physical phone on the same LAN: replace this example with the computer's LAN IP.
./gradlew --no-daemon :app:assembleDebug -PapiBaseUrl=http://192.168.1.100:8080

# USB-connected phone: forward the phone's port to the computer's backend port.
.tools/sdk/platform-tools/adb reverse tcp:8080 tcp:8080
./gradlew --no-daemon :app:assembleDebug -PapiBaseUrl=http://127.0.0.1:8080
```

Use your backend's actual port. The backend must be running; LAN access also requires listening on a reachable interface and allowing that port through the computer's firewall. `localhost` on the phone refers to the phone itself unless an ADB reverse tunnel is established. Rebuild and reinstall after changing the origin. To keep a local default, put `apiBaseUrl=http://...` in ignored `.tools/gradle-cache/gradle.properties` when using the documented `GRADLE_USER_HOME`.

Backend and reception changes must be deployed separately before the default production APK can use real accounts. No deployment is performed by these scripts. Use synthetic accounts in a dedicated test environment for acceptance testing.

## Reception and patient access

Patients must already exist in PatientRepository, having been registered by reception. On a phone's first use, POST `/auth/availability` with the identifier. A unique existing patient receives `loginAvailable: true` and `passwordSetupRequired: true` if no account exists or reception has reset it. This request does not create an account or issue a token.

When setup is required, the phone collects a new password and calls POST `/auth/set-password`. Only then is the account created. The phone next calls the normal login endpoint with the new password to obtain a JWT. It remembers completed onboarding locally to avoid repeating the availability step. Clearing local flags or using a second phone cannot overwrite an active password: the backend independently checks account state. No activation code is used, per the requested first-time flow, so knowledge of an identifier can allow initial account activation; clinic identity verification remains essential.

Passwords require at least eight characters, an ASCII digit, uppercase and lowercase letter, with BCrypt's maximum of 72 UTF-8 bytes. Bucket4j 8.10.1 throttles onboarding/login requests in a bounded process-local cache; no attempts collection is used. Limits and JWT revocation are process-local, consistent with the existing single-instance deployment; a cluster would require shared infrastructure.

The website reception controls update consent eligibility directly on the existing patient record and explicitly reset credentials when requested. Adults (AgeType.ADULT) can consent in the app automatically, even if portalSelfConsentEligible is missing or false. Children (AgeType.CHILD) require reception approval through portalSelfConsentEligible before in-app consent is enabled. Unknown age types remain ineligible. This flag is a child-approval permission, separate from the phone's local onboarding flag, and is rechecked when the signed consent is submitted. A reset revokes outstanding JWTs through the existing blacklist, removes uncompleted signing challenges, and revokes signing keys. Existing patient identities cannot be created in the app.

## API contracts

Patient APIs use `Authorization: Bearer <JWT>`, issued and verified by the existing JwtTokenProvider and Spring Security. The PATIENT authority is confined to patient routes and rejected by staff APIs. Access tokens expire after 24 hours. No PortalSession, setup-session token, generation/token-version field, PortalAccess entity, or attempts collection is used. Existing JWT blacklist support handles logout and password reset revocation; it holds in-memory revocation entries, not persisted login sessions. These revocations do not survive a backend restart, matching the existing blacklist's deployment limits.

| Method / path under `/api/patient` | Behavior |
| --- | --- |
| POST `/auth/availability` | `{identifier}` → `{loginAvailable,passwordSetupRequired}`; no token/account created |
| POST `/auth/set-password` | `{identifier,password}` → `{success:true}`; first-time/reset setup only; no token issued |
| POST `/auth/login` | `{identifier,password}` → `{token:<JWT>,mustChangePassword:false}` |
| POST `/auth/password` | `{oldPassword,password}` → replacement JWT; revokes older JWTs |
| POST `/auth/logout` | Revoke the supplied JWT |
| GET `/me`, `/areas` | Own account digest and attended registrations |
| GET `/areas/{registration}/visits` | Module, reception status/time, clinician and recorded form-entry time; no answers |
| GET `/areas/{registration}/prescriptions` | Prescribed drugs, patient instructions and dispensing status |
| GET `/areas/{registration}/dental/{module}` | Read-only dentition, actions, image metadata and consent text |
| GET `/areas/{registration}/dental/{module}/images/{id}` | Authorized original image bytes |
| GET `/keys`; DELETE `/keys/{id}` | List / revoke own signing keys |
| POST `/challenges` | Register-key or dental-consent challenge |
| POST `/challenges/{id}/complete` | `{signature}` → `{id,kind}` |
| GET `/receipts`; GET `/receipts/{id}.pdf` | Own immutable approvals / receipt download |

Staff endpoint: POST `/api/region/patient/portal/{area}/{patient}` with `{reset,selfConsentEligible}`. The existing website staff token is required.

## Signing and evidence

The app maintains an EC P-256 signing key in Android Keystore for each patient on the phone, shared across areas and modules. Before signing it matches the local public key with the authenticated `/keys` response (`publicKey`, `id`, `name`, `revoked`), so logout, re-login and clearing cached reads do not cause replacement enrollment. A missing/invalidated local key or a revoked server registration requires a replacement; an interrupted enrollment retries the existing local key. Older key records are retained for signed-receipt evidence. Strong biometric authentication unlocks each SHA256withECDSA operation, with no device-PIN fallback. New biometric enrollment invalidates the private key. No fingerprint images or biometric templates are available or stored. A strong biometric can be a supported face or fingerprint authenticator; the server does not identify the modality or the enrolled person.

Key challenge body: `{kind:"key",publicKey:<base64 X.509 SPKI>,name:<device label>}`. Consent challenge body: `{kind:"consent",registrationId,moduleId,keyId}`. Responses contain `{id,payload,expires,consentText}`. Sign the **Base64-decoded payload bytes**, return the Base64 DER ECDSA signature. The server stores the exact payload and verifies against its registered public key. Challenges expire in five minutes, are bound to the patient account, a separate cryptographic nonce and exact consent snapshot, and successful retries return the existing result. Revoked keys cannot sign. Historic evidence retains its public key after revocation.

Persistence uses typed entities in `Models/Portal` and `MongoRepository` interfaces in `Repository/Portal`. The service and routes contain no raw BSON Document or collection access. Typed MongoTemplate queries are confined to atomic repository fragments (credential compare-and-set updates) and index management. Collections are `portal_accounts`, `portal_keys`, `portal_challenges`, and `portal_receipts`. All extend the existing Model with BSON ObjectId `_id` / Java ObjectId `id`. PortalAccount shares the patient's ObjectId and has no redundant patientId field. Related portal IDs are ObjectIds; API IDs remain hexadecimal strings. Existing dental-record/image identifiers retain their established string schema. Identifiers and credential hashes are separate fields, never primary IDs. The current schema supersedes the earlier prototype's string portal IDs; existing prototype portal documents need an explicit migration before reuse. No migration or deletion of patient data is performed. Challenges have TTL cleanup. Patient approvals are additional evidence; existing staff-recorded consent and treatment authorization remain unchanged. PDF rendering uses the existing configured PHP/mPDF runtime. Receipts describe electronic approval without claiming certified legal status or displaying a fake fingerprint. No hardware attestation or certification-service integration is implemented.

## Patient UI

The Java Views client uses the free Apache-2.0 Material Components library (1.12.0), a Material 3 light theme, the site's teal palette and bundled Shabnam Persian font. Main destinations are areas, consent receipts and settings; page refresh is in the toolbar. Layout accounts for system bars and the keyboard.

Dental records show a horizontally scrollable adult/child chart, a visible treatment list with status/doctor/time, whole-mouth actions and attached-photo links. Tap a tooth for its actions and photos. Returning to the chart uses the already loaded record; use toolbar refresh for server updates. Empty records still display the chart and an explicit empty state. After referral/reception, the backend supplies an unsaved initial view even before the first clinical record is saved, so patients can read and sign consent before treatment. This read does not insert a clinical record. Missing registrations/referrals and non-dental modules still return 404. Matching signed mobile receipts now satisfy the staff dental consent prerequisite. Both patient and staff views resolve evidence for the same patient, registration, module, record ID and exact consent wording. Earlier valid receipts are recognized when the record is refreshed, without re-signing or a database backfill. GET remains read-only; the next normal clinical save retains the consent fields and receipt reference. Existing staff consent is preserved. The report identifies mobile consent as patient-confirmed and includes its receipt ID.

`./gradlew :app:testDebugUnitTest` checks full-screen chart visibility, FDI selection, treatment/photo labels, empty child records, back navigation and actual native drawing of treatment colors. It also writes synthetic screen previews to `app/build/reports/ui/`. These are Robolectric renders, not physical-device screenshots.

## Offline and acceptance checks

Successful reads are encrypted with AES-GCM in app-private files. The app shows last-fetch timestamps and network-failure cache fallback. Cached images and receipts are available after explicit download. Logout/account changes clear cache and credentials; manual clearing retains the JWT. Device backups and screenshots are disabled. Expired/revoked JWTs are cleared when the backend returns 401. Offline viewing cannot discover a server-side revocation until reconnection.

Signing, key management, account recovery and password changes need internet. Complete forms, clinical internal notes, guardian accounts, reminders, notifications, fingerprint readers and publishing are deferred.

Before clinical rollout, verify on a physical phone: first-password change; adult/primary charts and photos; offline reads/restarts; consent checkbox and biometric cancellation; exact consent snapshot; changed-text conflict; lost connection after signing and retry; key revocation/reset; PDF rendering; and another patient's denied access. Have the clinic approve consent wording and evidence handling. Never use real patient data in automated fixtures.
