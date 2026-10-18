# Jahadi / Asar project knowledge

Last reviewed: 2026-10-10. These notes come from the user's domain description and a static review of both repositories. They are an orientation guide, not a complete runtime or security audit. Recheck affected code before making changes and update these notes when durable facts change.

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
- No conventional backend `src/test` suite was found during review. Do not treat seeders or a frontend file named `MultiAnswer_Test.jsx` as evidence of automated coverage.
- This documentation task did not run application builds, integration tests, seeders, migrations, or deployments. The listed commands are entry points, not reported passing checks.
- `/var/www/asar` contains `build/`; before building there, determine whether that directory is served and use an isolated checkout or output directory when necessary.
- Verify meaningful behavior for the actual change: ownership/assignment checks, registration in the correct area, question/answer round trips, dates, and relevant report output. Documentation-only changes need file/reference checks.
- Keep durable discoveries here, distinguishing user intent from observed implementation and unresolved findings. Recheck versions and deployment details instead of treating this dated snapshot as permanent fact.
