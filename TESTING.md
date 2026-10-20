# Backend tests

Run the complete suite from the backend repository:

```sh
python3 scripts/test-backend.py
```

Prerequisites: JDK 11, Python 3, Maven (or the checked-in Maven wrapper), and a
local `mongod` executable. Maven dependencies must already be cached or be
downloadable. The current Lombok/compiler combination does not compile under
the environment's default JDK 21. The runner discovers JDK 11 at the standard
Linux paths when `JAVA_HOME` is unset; otherwise set it explicitly:

```sh
JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64 python3 scripts/test-backend.py
```

Set `MONGOD_BIN=/path/to/mongod` if MongoDB is not on `PATH`.

The runner starts its own MongoDB process on a dynamically selected loopback
port with a temporary data directory and no Unix socket. It supplies all six
integration-suite URI properties, runs `mvn clean test`, checks the Surefire
reports for failures, errors and skipped tests, then stops MongoDB and removes
its temporary files even when Maven fails. Each integration case also creates
and drops a uniquely named test database. Application profiles, credentials,
seeders and the application database are not loaded.

For a focused run, pass Maven arguments through the runner:

```sh
python3 scripts/test-backend.py -Dtest=PatientWorkflowMongoTest
```

To run only tests that do not require MongoDB:

```sh
JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64 mvn test
```

That Maven command intentionally skips the MongoDB suites. Use the Python
runner for a complete validation. Reports are written to
`target/surefire-reports/`; its XML files include individual parameterized
cases. `src/test/resources/logback-test.xml` limits framework logs to warnings
so failures and the test summary remain readable.

## Coverage

| Area | Behaviors checked |
| --- | --- |
| Authentication | Real JWT signing/parsing, identity/group/roles, absent and invalid credentials, expiry, signature rejection, logout revocation, stateless requests |
| URL authorization | Production security filter and role rules for admin, group, area, volunteer, reporter, trip-list, region and drug paths |
| Project/trip hierarchy | Distinct group ownership, per-trip read/write access, group-scoped lookup, project date limits, started-project/trip deletion guards, cleanup order |
| Area/module access | Area ownership, current activity interval, missing history/start time, definition versus assignment IDs, responsible/secretary distinctions, legacy role lists |
| Module assignments | Preserve existing staff when selecting modules, isolate areas, require local membership, append secretaries without duplicates, remove staff by role |
| Patient registration | Identity creation, serial allocation, area-specific registrations, duplicate identity rejection, repeat registration, legacy training state, lifecycle and reception guards |
| Screening | BMI and stored measurements, training status independent of measurements, screening referrals, trainer/owner access, request validation boundaries |
| Patient reception | Owner/doctor/secretary access, latest-referral selection, server reception time, cancellation, missing registrations/referrals, area isolation |
| Dynamic answers | Required/optional/nested questions, text limits, numeric values, checklist options/marks/metadata, table dimensions, invalid uploads, updating existing forms, latest-referral selection |
| HTTP contracts | Multipart answers/files, user/group identity, reception parameters, invalid IDs/payloads, existing error status codes, Persian digit normalization |
| Mongo workflow | Real repository permission queries, nested-area isolation, field mapping and persistence, secretary versus doctor access, idempotent registration |
| Existing regression suites | Admin dashboards and caches, global/group reports and filtering, pharmacy stock/dispensing, maternity referrals, patient PDF content/query mapping |

These are focused unit, HTTP/filter and MongoDB integration tests. They do not
claim exhaustive line or branch coverage of every backend service. External
SMS delivery, live systems, application deployment, and the PHP/mPDF runtime
are outside this automated suite. Main-source classes under `Tests/` are
seeders and are not invoked by this test command.

## Adding integration tests

Keep fixtures synthetic. Use a dedicated loopback URI property guarded by
`@EnabledIfSystemProperty`, a unique test database per case, and an `@AfterEach`
cleanup that drops only that database and closes its client. Do not use
`@SpringBootTest` with the application's database/profile settings for these
fixtures. New patient-workflow cases can use `backend.mongoUri`; existing
report/pharmacy suites retain their established properties, all supplied by
the runner.
