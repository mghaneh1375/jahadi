# Jahadi / Asar project knowledge

Last reviewed: 2026-10-19. These notes come from the user's domain description, a static review of both repositories, and the targeted implementation checks dated below. They are an orientation guide, not a complete runtime or security audit. Recheck affected code before making changes and update these notes when durable facts change.

## Repositories and stack

- Backend: `/home/projects/Jahadi`; Maven project, Java package `four.group.jahadi`, Spring Boot, Spring Security, Spring Data MongoDB, Lombok, and Jackson.
- Frontend: `/var/www/asar`; separate Git repository, React 18, React Router 6, Create React App 5 with CRACO, Material UI 5, Axios, Formik/Yup, and AG Grid.
- Database: MongoDB. IDs are generally BSON `ObjectId` internally and serialized as strings in API responses.
- The user described Spring Boot 2.7. The checked-in `pom.xml` currently declares Spring Boot **2.5.0** and Java **11**. Treat this as an unresolved version discrepancy; do not silently upgrade dependencies.
- The reviewed shell has Java 21 and Maven 3.9.12, while the project targets Java 11. Investigate JDK compatibility if a build fails. Frontend tooling observed: Node 22 and npm 9.
- Backend configuration lives in `src/main/resources/application.yml` and root `application-local.yml`. Inspect only relevant settings; do not copy credentials, connection strings, tokens, or patient data into this file or task output.

## Domain rules provided by the user

The application coordinates trips in different areas, registering patients and delivering services through modules defined dynamically by administrators.

1. A project belongs to a group and contains multiple trips.
2. A trip contains multiple areas.
3. An area belongs to a jahadgar user and has patients and assigned service modules.
4. Administrators create modules dynamically; modules can be added to different areas.
5. Each module can be assigned to multiple jahadgar users. Keep assignments scoped to the area where the module is used.
6. The three primary business access levels are admin, group, and jahadgar.

Terminology in the existing code varies: `jahadgar`, `JAHADI`, and frontend names such as `Mujahid` describe volunteer users. `region` API paths generally operate on the same area domain. `parvandeh` is a patient's record, `qarbal`/`gharbal` refers to screening, and `recepted` is the existing reception status field. Preserve existing API names unless a coordinated migration is requested.

## MongoDB relationships

| Concept | Representation | Important distinction |
| --- | --- | --- |
| Project | `Models/Project.java`, collection `project` | Stores `groupIds`; trip IDs/digests are transient response fields. The current model supports multiple associated groups, broader than the user's singular ownership description. |
| Trip | `Models/Trip.java`, collection `trip` | References `projectId`; embeds `areas`; stores `groupsWithAccess` for group permissions. |
| Area | `Models/Area/Area.java` | Embedded in a trip, with its own ID, `ownerId`, members, modules, geography, schedules, and activity history. It is not a standalone area collection in this model. |
| Module definition | `Models/Module.java`, collection `module` | Global definition with name, tab name, icon, embedded submodules, and referral/drug/experiment capabilities. |
| Module assignment | `Models/Area/ModuleInArea.java` | Embedded in an area; has its own assignment ID and a separate `moduleId` pointing to the definition. Stores responsible users in `members` and reception users in `secretaries`. |
| Patient identity | `Models/Patient.java` | Global patient information; separate from attendance and treatment within an area. |
| Patient registration | `Models/Area/PatientsInArea.java`, collection `patients_in_area` | Links `patientId` and `areaId`; holds turn number, training information, and module referrals. |
| Patient referral | `Models/Area/PatientReferral.java` | Embedded in the registration; links a module and holds `recepted`, reception time, referring user, forms, and experiments. |
| Completed form | `Models/Area/PatientForm.java` | Embedded under a referral; records `subModuleId`, `doctorId`, answers, marks, and external referral tracking. |

Backend file paths in the table and below are relative to `src/main/java/four/group/jahadi/` unless stated otherwise.

Do not confuse patient identity with a patient's registration in a particular area, a module definition ID with a module assignment ID, or a group ID with its owner's user ID. Area and module changes often require saving the containing trip. Review `Repository/TripRepository.java` and its nested queries before changing persistence.

Mongo fields commonly use snake_case through `@Field`, while Java and JSON often use camelCase. Repositories mix mapped `@Query` expressions and aggregation pipelines; verify field mapping in the relevant operation instead of copying a field name blindly. Custom serializers and transient enrichment fields also affect the response contract.

## Authorization and ownership

- `Enums/Access.java` declares `ADMIN`, `GROUP`, `JAHADI`, plus `REPORTER`, `TRIP_REPORTER`, and `WAREHOUSE_KEEPER`. The three primary business roles do not exhaust the implemented authorities.
- `Security/SecurityConfig.java` uses stateless JWT authentication, `JwtTokenFilter`, and BCrypt. It enables method security.
- URL rules explicitly protect `/api/admin/**`, `/api/group/**`, `/api/area/**`, `/api/jahadgar/**`, and other selected prefixes. `/api/region/**` falls through to the general authenticated rule; inspect service checks for area ownership and assigned responsibilities.
- `Service/Area/AreaUtils.java` contains area lookup, activity-state checks, and module membership/secretary checks. A null user argument can bypass checks in some helper overloads; understand the caller before reusing them.
- `Service/Area/ModuleServiceInArea.java` resolves module permissions and manages modules, members, secretaries, and completed area configuration.
- `Enums/AccessInModuleArea.java` defines `FULL`, `RESPONSIBLE`, `SECRETARY`, and `NONE`. Owners receive full module access in permission responses; assigned responsible users and secretaries receive their respective access values.
- Areas also have dispatchers, trainers, insurancers, pharmacy managers, equipment managers, and laboratory managers. These are scoped duties, not necessarily additional global login roles.
- Preserve group access and area ownership checks in every operation. Frontend visibility is only presentation; authorization must be enforced on the backend.

## Dynamic module and patient workflow

The working flow is: define module and submodules -> attach module to area -> assign users and secretaries -> register patient in area -> refer patient to modules -> receive patient and submit submodule answers -> report or follow up.

- Module definition API: `Routes/API/AdminAPIRoutes/ModuleAPIRoutes.java` under `/api/admin/module`, backed by `Service/ModuleService.java`.
- Area module APIs: `Routes/API/RegionAPIRoutes/RegionModuleAPIRoutes.java` and `Routes/API/JahadgarAPIRoutes/JahadgarModuleAPIRoutes.java`.
- Module forms consist of `Models/SubModule.java` and subclasses in `Models/Question/`; submodules can carry referral/post-action configuration and read-only links to other modules/submodules.
- `Enums/Module/QuestionType.java` lists `SIMPLE`, `GROUP`, `TABLE`, `CHECK_LIST`, `LIST`, and `MULTI_ANSWER`. `AnswerType.java` includes text, number, choices, ticks, uploads, and dates.
- Patient registration, referrals, reception, form validation/submission, and uploads largely live in `Service/Area/PatientServiceInArea.java`, reached through `Routes/API/RegionAPIRoutes/RegionPatientAPIRoutes.java`.
- `Service/ModuleFormService.java` contains an incomplete experimental-form method; inspect actual route callers before assuming this class implements the active form workflow.
- Area lifecycle and reception controls live in `Service/Area/AreaService.java`, including start/end history, `finished`, and `stopReception`. Form-related changes can depend on area activity state.
- Keep existing question IDs and enum spelling stable. Changes to form shapes need coordinated backend validation, frontend rendering, saved-answer compatibility, and exports.

## Backend navigation

| Area of work | Start here |
| --- | --- |
| Application startup and OpenAPI | `JahadiApplication.java`; default JVM timezone is `Iran`, with Mongo auditing enabled |
| HTTP routes | `Routes/API/`, grouped into admin, group, region, jahadgar, and other route classes |
| Request models and validation | `DTO/`, `Validator/`, and `Exception/` |
| Projects, trips, groups | `Service/ProjectService.java`, `TripService.java`, `GroupService.java` |
| Area operations | `Service/Area/AreaService.java`, `MembersServiceInArea.java`, `UserServiceInArea.java` |
| Data access | `Repository/`, `Repository/Area/`, and their `impl/` directories |
| Reports and dashboards | `Service/Area/ReportServiceInArea.java`, `Service/dashboard/`, `Service/GroupReportService.java` |
| Inventory and patient supplies | Drug/equipment services, area inventory models, log models, and their repositories |
| Mongo date conversion | `Config/MongoConfig.java` and `Utility/Utility.java` |
| Seed definitions | `Tests/` under main Java sources; these are application seeders, not a conventional unit-test suite |

`MongoConfig` registers custom `LocalDateTime` conversions and a Mongo transaction manager. Date handling must be checked against existing stored values and Tehran time semantics. Do not assume a conventional UTC round trip or that a transaction bean alone guarantees every operation is transactional.

## Frontend navigation and integration

Frontend paths below are relative to `/var/www/asar`.

- Read `/var/www/asar/agent.md` before frontend changes. It records the user's preference to reuse existing shared components, especially `AsarFormikInput` and `AsarFormikSelect` for Formik fields.
- `src/index.js`: React root, router, theme, and global styles.
- `src/App.js`: lazy-loaded pages, route declarations, Axios instances, and the API base URL. The reviewed source uses `https://asar.app`; a localhost URL is commented out. Local UI work can therefore call the remote API unless explicitly configured otherwise.
- `src/api/index.js`: shared HTTP methods and error handling. `src/api/{project,trip,area,group,jahadgar,user,admins,signin}.js` wrap domain endpoints.
- `src/api/token.js`: `emr_token` and `tokenUser` in localStorage; authenticated Axios requests use a bearer token.
- `src/MyContext.jsx`: current-user information, also cached as `my_information` in localStorage. `src/api/area.js` caches the active area per browser date. Account/permission/area changes may require cache invalidation.
- `src/pages/admin/`: administrator dashboards, projects, reporters, and thresholds.
- `src/pages/leaderGroup/` and `src/components/leaderGroup/`: group projects/trips, dashboards, inventory, patients, and delegated access.
- `src/pages/leaderGroup/dashboard/IranMapCanvas.jsx`: group dashboard province map. Per the user's clarification, its tooltip count label is `تعداد خدمات ارائه شده` (services provided).
- `src/pages/area/parvandeh.jsx` and `src/components/areaManager/`: area management, reception, assignments, and patient records.
- Dynamic forms: `src/components/areaManager/parvandeh/qarbal/qarbal.jsx`, `generalSieve.jsx`, `TableQuestion.jsx`, `MultiAnswer.jsx`, and related helpers.
- `src/pages/area/ModuleSection.jsx` renders the module tab selector; module/submodule data is fetched dynamically through the area APIs.
- Persian text, right-to-left presentation, and Jalali date libraries are established UI conventions. Preserve them in related changes.
- `craco.config.js` defines the `@` alias for `src`, also declared in `jsconfig.json`. Prefer CRACO scripts for builds using that alias.

## Reports and PDF dependency

Excel reports use Apache POI and the existing export services. Patient PDFs use `Service/Area/pdfExport/` to build report content and execute PHP through `PhpPdfConverter.java`.

The backend root contains `generate_pdf.php`, `composer.json`, fonts, and an installed `vendor/` directory. Composer declares `mpdf/mpdf` `^8.3`. PDF settings include `app.pdf.service.dir`, `php-bin`, and `timeout-seconds`. The PHP service directory needs the script, dependencies, fonts, and a writable temporary directory. A Java build alone does not validate the PDF runtime.


## Patient PDF report coverage (2026-10-12)

- `Routes/API/RegionAPIRoutes/RegionPatientAPIRoutes.java` exposes `patientReportPdf/{patientId}` with an optional `areaId`. With an area, it passes that registration only; without it, it passes the patient's registrations across areas.
- `PdfReportService` retains dynamic sections and the patient-service sections built by `PatientServicesReportBuilder`. Training/screening has priority 100 and is sorted before every other section; the other sections keep their existing relative order. The patient header includes insurance. New sections use the existing `ModuleSection`/`SubModuleSection`/`VisitBlock` and `TableRendered` HTML pipeline, with Persian labels, Jalali dates, and area names.
- Training/screening comes from `PatientsInArea.trainForm` and the separate `trained` flag. Saving screening measurements does not itself set `trained`; report the stored status independently. Include height, weight, BMI, lice status, cultural-package/shampoo receipt, and notes. No training timestamp is stored, so the report explicitly labels the registration date as the area's patient-record creation date.
- Prescriptions and actual dispensing come from `patient_drug`: prescribed and dispensed names/counts, dose instructions, usage schedule, dispensing status/date/staff, and both descriptions. Keep manual pharmacy records with no dynamic module.
- Laboratory requests are `PatientReferral.experiments`, independently of completed dynamic forms. Include experiment translation, requesting module/doctor, request date, and reason. The current model stores requests, not lab result values.
- External services are in `external_referral_service`: service/location/date, costs and contributions, attendance/nonattendance notes and counts, payment history, and call history. Attach tracking status/date from the linked `PatientForm` when available; retain services even when the linked form is absent. Do not invent currency units that are not declared by the existing data/UI.
- Drug and external-service queries bind both `patientId` and the nonempty list of selected registration area IDs. Do not substitute unrestricted area-only queries or pagination intended for dashboard lists. Area names and service staff names are loaded in batches; include only sections with recorded data and tolerate absent legacy fields/lists/dates.
- HTML escaping remains centralized in `PatientReportHtmlBuilder`. `VisitBlock` has optional doctor/time captions so a service registration date is labeled correctly and training/lab tables do not acquire fictitious physician metadata.
- PDF regression tests and Mongo field-mapping checks are under `src/test/java/four/group/jahadi/Service/Area/pdfExport/`. On 2026-10-12, all nine checks passed and a synthetic fixture was rendered by the installed PHP/mPDF converter; the generated PDF retained dynamic answers and every new service section. Validation did not query live MongoDB or real patient data. Use Java 11 for the current Lombok/toolchain (`JAVA_HOME=/usr/lib/jvm/java-11-openjdk-amd64` in this workspace); the default Java 21 compiler fails before tests. `spring-boot-starter-test` is a test-only dependency.
- Equipment inventory and area staffing lists have no per-patient service record in the reviewed models; do not present area inventory activity as treatment received by a patient. Existing dynamic question rendering gaps (including `TABLE`) are separate from the added static-service coverage.


## Group patient list and filters

- The group table is `/var/www/asar/src/pages/leaderGroup/patients/GroupPatients.jsx`. Its list endpoint is `GET /api/group/patient/list`; `GET /api/group/patient/filters` supplies group-scoped historical area names, trip names, and city strings.
- `GroupPatientFilter` binds optional `name`, `identifier`, `city`, `ageType`, `sex`, `areaId`, `tripId`, and legacy `search`. Age values are `ADULT`/`CHILD`, gender values are `MALE`/`FEMALE`. Name/identifier/search are literal, case-insensitive substring matches, not user-supplied regex. City matches the stored area city string, including older areas without city IDs. The former lowercase `areaid` query key remains accepted as an alias.
- `GroupPatientsRepository` starts with trips belonging to the authenticated group, restricts the areas, joins registrations and patients, and applies patient filters before grouping and pagination. Accepted-service counts include only registrations in that scope. Rows are ordered by the latest scoped registration descending, then unique patient ID ascending; area history is sorted by trip name, area name, and ID.
- Patient rows and total count use the same aggregation input through `$facet`. Respect requested `pageIndex` and `pageSize`; do not reintroduce the previous hard-coded limit of ten or paginate an unordered `$group` result. `needTotalElements` defaults to true.
- On 2026-10-12, all 19 backend checks passed, including seven checks against an isolated local MongoDB, route binding, and PDF priority. The actual PHP/mPDF output showed training on the first page.
- MongoDB integration checks under `src/test/java/four/group/jahadi/Repository/Area/` are enabled by `-Dgroup.patient.mongoUri=mongodb://127.0.0.1:<port>`. They create and drop databases with unique test names. Run them against a separate temporary MongoDB instance; application configuration is not used. Route binding tests and PDF priority checks are included in the normal suite.

## Admin Jahadgar monitoring (2026-10-18)

- User intent: add the group's `رصد جهادگران` view to the admin dashboard with global Jahadgar statistics. `/var/www/asar/src/pages/admin/dashboard/Dashboard.jsx` adds this tab alongside the existing province distribution tabs and reuses `GroupMembersReport.jsx` with an admin fetch function and global wording. Its default fetch function remains group-scoped for existing callers.
- `GET /api/admin/dashboard/members-report` returns the existing `GroupMembersReport` shape: total members, male/female counts, unique members in active areas, field-of-study/birth-decade/attendance charts, and `refreshAt`. The production `/api/admin/**` rule restricts it to `ADMIN`; group and Jahadgar identities cannot retrieve the global report.
- `Repository/AdminMembersReportRepository.java` starts from nondeleted (`remove_at: null`) users whose `accesses` contains `JAHADI`, across all groups and including users without a group. It includes all account statuses. Unknown gender contributes to the total without being counted as female. Missing or invalid birthdays omit only the birth-decade entry, retaining the user in other statistics.
- Active volunteers are counted once per user with membership in at least one area whose stored start/end interval includes the current time. Deleted users, dangling membership IDs, and users without Jahadgar access do not contribute. Match the existing group dashboard's attendance buckets: legacy `old_trips_count` plus area memberships, rather than distinct containing trips. The aggregation uses the configured Mongo date converter for comparisons.
- The global report has its own `admin-members-report` cache under key `all`, cleared by the existing five-hour scheduled eviction. `forceReload=true` recomputes and replaces this cached value. The admin UI retains refreshed data when switching tabs and refreshes through the admin endpoint.
- Regression checks cover synthetic Mongo data, empty/malformed demographic data, active-user deduplication, cache replacement, production URL authorization, lazy admin loading, and separate admin/group refresh requests. Mongo checks are enabled by `-Dmembers.report.mongoUri=mongodb://127.0.0.1:<port>` and create/drop uniquely named test databases; use an isolated temporary MongoDB. Frontend `package.json` maps the established `@` alias for Jest, so `CI=true npm test -- --watchAll=false --runInBand --runTestsByPath src/pages/admin/dashboard/Dashboard.test.jsx` works without extra alias flags. The isolated frontend production build passed with existing warnings; output was directed to `/tmp` via `BUILD_PATH`, without replacing the served `build/` directory.
- Validation on 2026-10-18: all 27 backend checks passed with both Mongo integration suites enabled against a separate temporary database, and all four frontend dashboard checks passed. No live application database was queried.

## Admin all-trip monitoring (2026-10-18)

- User intent: add `رصد کل اردوها` alongside the admin Jahadgar tab, with the group view's trip/area/province/city totals, monthly chart, and province map aggregated globally. The admin dashboard reuses `AllTripsInfo.jsx` and its existing map, passing admin fetch functions; group callers retain their default APIs.
- `AdminDashboardAPIRoutes` exposes admin-only `GET /api/admin/dashboard/all-trips`, `/get-trips-per-month?year=1405`, and `/per-province-trips?from=1405-01-01&to=1405-12-29`. They retain the existing `GroupStatistics`, `TripsPerMonthDto`, and `PerProvinceDto` response shapes and refresh timestamps. Totals use `forceRefresh=true`, matching the group route; monthly/province reports use `forceReload=true`. The shared totals view now sends the route's correct `forceRefresh` parameter.
- `AdminTripsReportRepository` aggregates the trip collection directly, without expanding group access lists. Shared trips therefore count once globally. Total trips include trips without areas; area IDs and nonempty province/city names are counted distinctly. Missing geography does not create a province/city entry.
- The admin monthly chart counts each trip by its `start_at`, using all twelve actual Jalali month boundaries, including leap-year and year-end boundaries, and returns zero counts for missing months. It uses the configured Mongo date converter. The existing group backend's Gregorian month aggregation is unchanged.
- The global province map counts distinct trips per province whose area intervals overlap the inclusive selected date range. Several areas of the same trip in one province contribute once. The map initially keeps the existing last-year range and supports explicit dates and refresh. Admin tooltips use `تعداد اردوها`; the user-specified group tooltip remains `تعداد خدمات ارائه شده`. Both Persian/Arabic and ASCII digits are accepted by admin date/year parsing; invalid dates and reversed ranges are rejected. Clearing a map date selection restores its default bound.
- `AdminTripsDashboardService` caches global totals, monthly reports by year, and province reports by date range separately, under `admin-all-trips`, `admin-trips-per-month`, and `admin-per-province-trips`. Forced refresh replaces the selected cached result; the existing five-hour job clears these caches. The admin page preserves refreshed totals across tab switches, and monthly requests ignore late results from a previous year.
- Validation on 2026-10-18: all 35 backend checks passed, including the new Mongo trip report suite, cache replacement, and authorization for all three endpoints. All eight frontend dashboard checks passed, including the earlier Jahadgar checks, admin/group API separation, year changes, province date filters, and refresh. The new Mongo checks use `-Dtrips.report.mongoUri=mongodb://127.0.0.1:<port>` with isolated databases; no live data was queried.

## Admin patient monitoring (2026-10-18)

- User intent: add `رصد کل مراجعین` to the admin dashboard with the group patient statistics view applied to all patients. The page reuses `PatientsStat.jsx`, loading global totals and filter metadata on first opening. The earlier admin volunteer and all-trip tabs remain available.
- Admin-only routes are `GET /api/admin/dashboard/get-patients-stat`, `/get-patients-answers`, and `/patient-filter-options`. Statistics accept optional `tripId`, `areaId`, and module-definition `moduleId`; answers require `moduleId` and accept the other two filters. Both reports support `forceReload=true`. Existing `PatientStats` and `PatientsAnswersDto` response shapes and timestamps are preserved. Filter metadata contains only area/trip/module digests, without patient or staffing records.
- With no filters, `AdminPatientsReportRepository` counts each identity in `patient` once, including patients without referrals or registrations. Filtered totals select registrations first, combining the selected area, containing trip, and referral module, then deduplicate by patient ID. Registrations without referrals still count under trip/area filters. Missing patient identities do not inflate filtered counts or saved-answer statistics. Unknown gender/age contributes to total without being assigned an invented demographic category.
- Saved-answer statistics retain the group report's supported checklist question/option counts. The query filters registrations by trip/area and module before expanding saved forms and aggregates counts in Mongo. Removed/unknown saved option values are ignored, and modules without supported questions return an empty timestamped report. The statistic counts recorded answers, while demographic cards count unique patients.
- The shared UI now selects trip, area, and module IDs directly, tolerating duplicate names and underscores in names. Changing a trip clears area/module selections; changing an area clears module selection. Clearing or changing filters invalidates older pending results. Existing group callers keep their group APIs. Admin refresh uses admin APIs and retains refreshed global totals across tab switches.
- `AdminPatientsDashboardService` separately caches statistics and answer reports by all selected IDs under `admin-patients-stat` and `admin-patients-answers`; forced refresh replaces the selected entry. The existing five-hour cache job clears both. Metadata is loaded without a server cache.
- Validation on 2026-10-18: all 45 backend checks passed, including five global patient Mongo checks, service/cache checks, and production authorization for all three new routes. All twelve dashboard UI checks passed, including the earlier admin tabs, patient filters/refresh, group API preservation, and stale-response handling. Mongo checks use `-Dpatients.report.mongoUri=mongodb://127.0.0.1:<port>` with isolated temporary databases. No live application database or patient data was used.
- The final frontend production build containing all three admin monitoring tabs passed with existing warnings. `BUILD_PATH` kept output in `/tmp`; the served frontend build and the user's existing API base URL change were preserved. The temporary test MongoDB was stopped after validation.

## Consolidated admin province metrics (2026-10-19)

- User intent, illustrated by the two root screenshots dated 2026-10-19: merge the separate province-distribution tabs into `رصد کل اردوها`, select the map metric from a dropdown, and show all metric values when a province is clicked. The admin dashboard now defaults to this tab and retains `رصد جهادگران` and `رصد کل مراجعین` as its other tabs.
- `/var/www/asar/src/pages/admin/dashboard/components/ProvinceMetricsMap.jsx` coordinates the existing six admin province endpoints: trips, volunteers, patient reception, drugs, external services, and external-service funding. It uses one applied date range for every metric, requests them in parallel, and exposes each result as it arrives. Changing the selected metric uses the already fetched report; a slow or failed unrelated report does not block a successful map. Outdated responses cannot overwrite a newer range.
- The compact map is the existing group `IranMapCanvas.jsx` with optional controlled report/threshold props, a header slot, and an accessible province-click callback. Group callers retain their default fetching and tooltip label. Admin `AllTripsInfo.jsx` uses a map slot and hides its three action cards to match the reference's totals/monthly-chart/map layout. The metric selector reuses `AsarSelect`, which now accepts optional standard `inputProps`.
- Clicking a province, or activating it with Enter/Space, opens a dialog containing all six metrics from the same report range. An absent province in a successful report contributes zero; failed reports are marked unavailable, rather than shown as zero. The dialog has the reference's `متوجه شدم` close button. Threshold settings reuse `ThresholdForm`, save the selected metric's existing report type, and update that metric's map colors independently. Configured zero thresholds are preserved.
- The financial endpoint serializes `count` as a string already divided by one million through `NormalizeByMilionSerializer`. The consolidated view converts that string to a number once and labels the value `میلیون`, without dividing it again or inventing a currency unit. The other metric count definitions and aggregation queries are unchanged.
- The six existing `/api/admin/dashboard/*PerProvince` routes now accept optional `forceReload=true`. Dedicated `@CachePut` service methods recompute and replace the corresponding metric/date cache entry; ordinary requests retain their existing cache behavior and admin authorization. Date strings are normalized after URL decoding so Persian and ASCII picker values share a consistent request format.
- A local production-browser preview was attempted with synthetic API interception and an isolated Chrome profile, but Chrome's `Page.navigate` repeatedly timed out before loading local assets. Do not treat this attempt as completed visual/browser validation. The reference images were inspected directly, and interaction behavior is covered by the dashboard regression tests.
- Validation on 2026-10-19: all 47 backend checks passed with the four synthetic Mongo suites enabled, and all 16 dashboard UI checks passed. The final isolated production build passed with existing warnings. New checks cover all six cache refresh paths, merged tab/dropdown behavior, all-metric province details, financial string conversion, failed/empty reports, per-metric threshold saves, and stale date-range results. The temporary MongoDB was stopped; the served build, screenshot references, and unrelated frontend changes were preserved.

## Admin current trips and province group details (2026-10-19)

- The admin dashboard also has `مدیریت اردوهای جاری`, reusing the group's `CurrentReport.jsx` and its trip/area/module filters, patient totals, volunteer gender counts, and module waiting/reception counters. The admin tab loads `GET /api/admin/dashboard/active-trips` on first opening and retains successful results while mounted, with explicit loading, retry, and empty states. Its report covers all currently active areas across groups; a shared trip is fetched once. The default admin tab remains `رصد کل اردوها`.
- `Service/dashboard/ActiveTripsReportService.java` builds both admin and group current-trip reports. Its `allActiveTrips()` and `forGroup(groupId)` entry points use separate repository queries; the group entry point requires a nonnull group ID and never falls back to global access. Active means the area's recorded start/end interval contains the current time, matching the group dashboard. The group's route retains its former null body for an empty report; the admin route returns `{activeTrips: []}`. The report batches member and patient-count queries, initializes missing counters to zero, and exposes trip IDs for disambiguation. Unknown member gender is not counted as female.
- The shared current-trip UI filters use trip, area, and module IDs, with name fallbacks for older data. Changing a parent filter clears its dependent filters. This keeps similarly named trips/areas from different groups separate. The existing autocomplete component supplies numbered labels for duplicate names.
- Opening a province dialog lazily fetches `GET /api/admin/dashboard/province-group-trips?province=...&from=...&to=...`, using the map's applied Jalali range. It returns only `groupId`, `groupName`, and `tripCount`, ordered by trip count descending. The aggregation follows the existing province-trip report's trip and area interval rules, matches the exact province, and counts a distinct trip once per assigned group from `groups_with_access`; duplicate areas/access entries do not inflate counts. Read-only group assignments and inactive historical groups remain included, while dangling group references are omitted. A shared trip can therefore contribute to several group rows. The endpoint is uncached and restricted by the production admin URL rule.
- Province group details have independent loading, retry, and empty states; closing the dialog, changing province, or applying a new range prevents older responses from replacing the current list. The six existing province metric values remain available while the group list loads.
- The admin map's inner SVG wrapper now fills its available width, with the existing dashboard column/container sizing unchanged. Refresh sits with the map toolbar actions, and the metric dropdown is constrained to its header width, including ellipsis for long metric names. These styles apply to the controlled admin map; group map sizing and fetching remain intact.
- Validation: the backend regression results total 53 passing checks, including isolated Mongo aggregation/query checks and production access checks for the two new routes. The route response assertions explicitly request JSON, matching the frontend, because the bare test client otherwise negotiates XML. All 20 dashboard UI checks and the isolated `/tmp` production build passed, with existing project warnings. No live database, served build, deployment, or unrelated frontend changes were modified. A further isolated headless Chrome rendering attempt failed to start, so visual browser validation remains unavailable in this environment.

## Frontend dashboard cleanup (2026-10-19)

- The admin dashboard no longer calls the legacy `/api/admin/dashboard/` overview endpoint: its result only fed the discarded cards/current-area strip. The unused request, loading/data state, imports, and commented markup were removed. `getDashboardData` and `getAdminPerProvinceTrips` were removed from the frontend API module; their backend endpoints remain available.
- The consolidated map supersedes the six files formerly under `src/pages/admin/dashboard/components/perProvinceStats/`, the old overview `Cards.jsx` and `ActiveArea.jsx`, and the duplicate `src/components/map/IranMapCanvas.jsx` with its unused province JSON. These ten files were removed. The shared dashboard map remains `src/pages/leaderGroup/dashboard/IranMapCanvas.jsx`; the shared `Card.jsx` remains in use across reports. `AllTripsInfo.jsx` no longer accepts the unused `fetchProvinceReport` prop.
- `src/pages/icons.jsx` loads SVG component files dynamically through Webpack `require.context`. Icons without direct imports can still be used by this gallery; inspect dynamic module contexts before deleting apparent unused assets. The trip, new-user, and settings icons and their shared styles were retained for this reason.
- The dashboard regression suite still has twenty checks. The former test of the unused admin province API adapter now covers the actual default group map date/refresh path; the consolidated admin metric date/refresh checks remain in place. Tests no longer mock removed components or API helpers.
- Validation: all twenty dashboard checks passed, no references to removed dashboard code remain, and the final isolated production build passed with existing project warnings. Broader legacy-page/API cleanup is pending review and has not been applied; the user's local API URL and unrelated files were preserved.

## Pharmacy prescription and immediate dispensing (2026-10-19)

- User intent: assigned pharmacy responsibles can suggest drugs from the patient's `داروخانه` tab and immediately dispense the entered quantity. Doctors keep the existing module prescription flow. The existing assignment is `Area.pharmacyManagers`; area owners retain the established pharmacy permission.
- `POST /api/jahadgar/drug/advice/{patientId}/{areaDrugId}` accepts the existing validated `AdviceDrugData`. The backend derives area/drug IDs and names from area inventory, checks pharmacy access, requires a started area and registration of that patient in the same area, and rejects insufficient stock. The existing three-ID doctor route remains pending-only and does not decrement inventory.
- New pharmacy entries set `doctorId` and `giverId` to the authenticated user, `suggestCount` and `giveCount` to the entered amount, `giveAt` to the current server time, `dedicated=true`, and `moduleName=داروخانه`, with no `moduleId`. Usage instructions and prescription description come from the request; substitution fields and separate delivery description remain empty. Existing field names (`doctor_id`, `give_count`, `give_at`) and report/list shapes are preserved; no migration is required.
- `DrugServiceInArea.adviceByPharmacy` uses the service's existing synchronization/stock-lock convention and deducts stock once. A failed prescription insert attempts to restore stock; locks are released in `finally`. These are in-process locks and compensating writes, rather than a distributed lock or a multi-document transaction.
- The frontend pharmacy tab loads the existing area's `pharmacy` permission before enabling entry. Pharmacy mode takes precedence over a module ID left in the URL; dynamic doctor-module forms retain doctor mode. Permission failures disable entry and offer retry. Manual and bookmarked entries share the chosen mode, guard duplicate submissions, and refresh the patient's drug rows. Bookmarked quantities come from the bookmark's `amount`. Delivered rows show their delivery time and no longer offer quantity editing.
- Validation: all 68 backend checks passed, including 15 new pharmacy service/route/Mongo checks and all existing isolated Mongo suites. The three new Mongo checks cover owner/manager permissions, other-area denial, lifecycle/registration rules, stored field mapping, stock deduction, and delivered-list inclusion using unique temporary databases. All 29 frontend checks passed on a standalone rerun, including nine new pharmacy checks; two existing dashboard checks had timed out during the earlier concurrent build. The isolated `/tmp/asar-pharmacy-production-build` production build passed with existing warnings. The temporary MongoDB was stopped. No live database, patient data, served build, deployment, or unrelated changes were modified.

## Maternity screening dual referral (2026-10-19)

- User intent: clicking `ارجاع` in `غربالگری مامایی` should refer the patient to both the existing `مامایی` module and `متخصص زنان`. If only one destination is assigned to the current area, refer to that destination; if neither is available, retain the existing no-op behavior.
- `PatientServiceInArea.addReferralForPatientBySubModule` implements this exception only when the source module is named `غربالگری پایه` and the submodule is named `غربالگری مامایی`. It resolves destination IDs from the stored module definitions using the exact seeded names `مامایی` and `متخصص زنان`, then filters them against the current area's assigned module IDs. Other submodules continue using their configured `referTo`. Renaming these definitions requires revisiting the exception.
- Both referrals use the existing `doAddReferral` helper and one registration save. Existing outstanding referrals are retained without duplication; a previously received referral can be followed by a new referral, matching existing behavior. Source-module access, area activity, patient registration, and source-referral checks remain in place.
- The existing submodule referral endpoint and frontend button are unchanged. No seeder rerun, data migration, or backfill of earlier referrals is needed.
- Validation: all 88 backend checks passed with Java 11, including 20 new referral service cases and all five existing MongoDB suites against an isolated temporary localhost MongoDB. Tests cover both/one/no available destinations, missing definitions, duplicate prevention, reception history, ordinary referrals, authorization, registration, and area lifecycle. No live application database or patient data was used.

## Backend test expansion (2026-10-19)

- User intent: complete backend testing. The automated suite grew from 88 to **270 passing checks in 29 test classes**, adding 182 cases for JWT authentication and production URL authorization, project/trip lifecycle and group write permissions, area/module ownership and assignments, patient registration/reception/screening, dynamic answer submission, input validation, multipart route binding, and actual MongoDB workflow persistence/query scoping. These focused tests do not establish exhaustive line/branch coverage of every service.
- `python3 scripts/test-backend.py` is the complete local test entry point. It requires Python 3, JDK 11, Maven (or the wrapper), and `mongod`; it discovers the usual Linux JDK 11 path when `JAVA_HOME` is unset. `MONGOD_BIN` can select another installed MongoDB executable. It runs `mvn clean test` against its own loopback-only MongoDB on a temporary port/data directory, supplies all six integration-suite URI properties, rejects skipped/failing reports, and stops/removes its MongoDB on exit. See `TESTING.md` for focused commands and coverage boundaries. Ordinary `mvn test` still intentionally skips Mongo suites without their opt-in properties.
- The new `backend.mongoUri` suite uses real repository proxies and synthetic patients/trips/modules, separate unique databases, and the application's custom Mongo date conversions. It verifies stored snake_case fields, current-area membership/module matching, owner access, secretary reception without doctor-form access, repeat registration, and ended-area denial. It does not load application profiles, secrets, seeders or live data. Test-only logging now limits framework output to warnings.
- Regression tests demonstrated and fixed three defects: `AreaUtils.findModule`'s responsible-or-secretary overload rejected secretary-only assignments; `findStartedArea` threw an index error for empty activity history (and now rejects missing start times as a domain validation error); `JwtTokenFilter` allowed invalid-token `AuthenticationException`s to escape instead of continuing as unauthenticated. Revoked tokens also clear any current authentication. Doctor-form writes retain their separate responsible-only helper and are verified to reject secretary-only access. Existing URL role rules and API field names are preserved.
- Final validation: Java 11 full run passed **270 tests, 0 failures, 0 errors, 0 skipped**, including all six Mongo suites, using only disposable synthetic databases. The runner's missing-tool error was also checked. Existing Maven system-dependency/deprecation warnings remain. The frontend was consulted for reception/multipart contracts; its existing changes were preserved. SMS delivery, PHP/mPDF runtime execution, deployments and exhaustive coverage remain outside this automated suite.

## Review findings to revisit

These observations were not changed as part of the documentation task:

1. **Framework discrepancy:** user reports Boot 2.7; source declares Boot 2.5.0. Confirm the intended/deployed version when a framework task requires it.
2. **Unauthenticated cleanup route:** `Security/SecurityConfig.java` permits `/api/drug/removeRedundants`; `Routes/API/GroupAPIRoutes/DrugAPIRoutes.java` exposes a GET handler calling `drugService.removeRedundants()`. Review this route's exposure before relying on the current security configuration. Seed/test paths also appear in the whitelist; their runtime availability needs separate verification.
3. **Dynamic question coverage:** `QuestionType` includes `LIST` and `MULTI_ANSWER`, while `Models/Question/Question.java` explicitly registers only `GROUP`, `CHECK_LIST`, `SIMPLE`, and `TABLE` in Jackson subtype annotations. Trace other serialization/conversion paths and verify actual request round trips before declaring a type supported or changing it.
4. **Network error handling:** `src/api/index.js` directly dereferences `error.response.status` in the GET catch handler. Errors without an HTTP response can cause a secondary exception. Other shared error paths also assume a response exists.
5. **PDF timeout:** `PhpPdfConverter` reads all process output before its timed `waitFor`. A stalled child process can block the read before the configured timeout takes effect. Check this when addressing export hangs.

## Working and validation guidance

- Read both repositories when an API or form change crosses the frontend/backend boundary. Keep changes scoped to the task and preserve unrelated work already present in either Git repository.
- The user prefers autonomous progress without repeated routine confirmation. Continue within authorized scope while honoring the environment's required approvals; this preference does not disable sandbox controls.
- Backend build entry points: `./mvnw -DskipTests package` or installed `mvn -DskipTests package`. Use an appropriate JDK and verify configuration before starting the application with a local profile.
- Frontend entry points: `npm run cstart` and `npm run cbuild`; `npm test -- --watchAll=false` is the declared test entry point. Dependency versions are captured in `package-lock.json`.
- Backend regression suites now live under `src/test`. Main-source seeders and a frontend file named `MultiAnswer_Test.jsx` are separate from these automated checks.
- This documentation task did not run application builds, integration tests, seeders, migrations, or deployments. The listed commands are entry points, not reported passing checks.
- `/var/www/asar` contains `build/`; before building there, determine whether that directory is served and use an isolated checkout or output directory when necessary.
- Verify meaningful behavior for the actual change: ownership/assignment checks, registration in the correct area, question/answer round trips, dates, and relevant report output. Documentation-only changes need file/reference checks.
- Keep durable discoveries here, distinguishing user intent from observed implementation and unresolved findings. Recheck versions and deployment details instead of treating this dated snapshot as permanent fact.
