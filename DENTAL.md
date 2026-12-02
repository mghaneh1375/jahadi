# Dental module

The dental module has dedicated clinical storage and an SVG tooth chart. Existing dynamic modules are unchanged. Fingerprints, true 3D rotation, mixed dentition, and imaging-device integration are excluded.

## Activation

1. Deploy the coordinated backend and frontend changes through the normal release process.
2. As an administrator, call `POST /api/admin/module/setupDental` once. Repeating it returns the same definition. It does not attach the module to any area or change existing definitions.
3. Add `دندانپزشکی` through the existing area configuration screen and assign responsible staff and secretaries normally.
4. Register/refer/receive patients with the existing workflow. Open standalone dental screening for screening answers; use dentistry for consent, examination images, and treatment. The dental sidebar has one entry to `/dental-dashboard?areaId=…&moduleId=…`. Old dental `/module?<moduleId>?<tab>` bookmarks redirect there; other modules keep their generic queues.

No existing patient data migration, automatic startup seeding, live data access, deployment, or paid asset license is required. Do not rerun the destructive legacy module seeder to activate dentistry.

## Contracts and behavior

- Module definitions carry `kind`, defaulting to `DYNAMIC`; dentistry uses `DENTAL`. Assignment responses for tab navigation include the transient kind. Existing module IDs, referral and reception APIs stay intact.
- Dedicated APIs are under `/api/region/dental/{area}/{module}/{patient}`: GET record, PUT `screening`, POST `actions`, PUT/DELETE `actions/{id}`, POST `images` (multipart `file`, query `tooth`), GET/DELETE `images/{id}`, and GET `consent.pdf`. Every mutation supplies the current `version` (screening in its body, others as a query parameter). Conflicts return 409 and require an explicit reload.
- The dashboard UI has no date filters and requests all area dental activity. Its clinician/patient lists use the shared CustomTable, with reception/cancellation controls on patient rows. There are no manual refresh/back buttons; successful reception changes reload automatically. Waiting rows omit clinical record links; received rows retain them. `queuePosition` supplies the `نوبت` display, independently numbered within each list in latest-referral order (registration timestamp fallback, patient ID tie-break), without assigning persistent ticket numbers or rewriting the legacy `turn` field. GET `/api/region/dental/{area}/{module}/dashboard` still supports optional inclusive ISO local datetime `from`/`to` filters for API compatibility. Queue rows use each patient's latest dental referral creation time; completed-action statistics use action creation time. Waiting/reception counts are shared, with completed actions attributed to the original recording clinician. There are no per-clinician waiting counts.
- Dental documents use `dental_record`; image bytes use separate `dental_image` documents with UUID identifiers. Images are not publicly served. Include both collections in normal database backup/restore policies. JPEG/PNG files are limited to 10 MB and 40 million pixels; each multipart request contains one image. The UI uploads multiple selected images sequentially and preserves successfully uploaded images if a later upload fails.
- Responsible staff and the area owner can read clinical records; writes also require a currently started area. Secretaries can view the dashboard and use existing reception duties, but cannot read dental clinical records or image bytes. Patient registration and dental referral are required for clinical records.
- A single record per patient registration and dental module spans repeat referrals in the same area. It is separate from other areas and from the patient's global identity.
- Saved consent captures text, patient name, recorder, and server time. It is required for treatment actions, including actions marked not done, but not examination or uploads. Acceptance cannot be removed through the screening form. No legal-signature or biometric claim is made.
- Adult FDI teeth are 11–18, 21–28, 31–38, 41–48; primary teeth are 51–55, 61–65, 71–75, 81–85. Dentition cannot change once actions/images exist. Restoration surfaces record a count, not anatomical surface selections.
- The SVG illustrations are original code assets. Multiple action colors coexist on each crown; pending actions use hatching. Whole-mouth scaling/fluoride entries color all teeth but count once in statistics. Their form explicitly warns that selecting one tooth does not limit the action; saving or editing either requires a whole-mouth confirmation. Cancel saves nothing.
- Prescription and internal referral sections reuse existing services. The standard external-referral submodule is attached to the dental definition and uses the existing dynamic external-referral form and reporting contract; dental clinical data itself is not encoded as dynamic questions.
- PDF conversion uses the existing PHP/mPDF service and its configuration. The frontend build remains separate from deployment; API base URLs are unchanged.

## Validation

Backend regression tests cover FDI/action rules, real Mongo persistence and optimistic conflicts, consent enforcement, staff/area isolation, image validation and deletion, and shared dashboard counts. Frontend checks cover keyboard tooth selection, simultaneous action colors, whole-mouth filters, consent enforcement, save payloads, retry/draft preservation, and image guards. Synthetic Chrome checks cover desktop/mobile rendering, action submission, and dashboard loading. No live patient data is used.

### Screening placement

Run the existing explicit admin dental setup operation to refresh module definitions. It adds dental screening and external referrals to `غربالگری پایه`, preserves unrelated basic-screening sections, and removes dental external-referral sections. Fresh seed definitions include the same sections. No patient records are migrated; remove disposable test records manually if necessary.

Dentition defaults to reception `ageType`, with a registration-scoped screening override. Clinical actions/images lock dentition. Consent and imaging saves do not write screening answers. Dynamic forms and basic-screening Excel reports own the relocated answers; dental Excel retains clinical data and consent. Concurrent screening/clinical writes are serialized within the application instance; this lock does not coordinate multiple backend instances.

## Complete saved-data patient report

`GET /api/region/dental/{area}/{module}/{patient}/report.pdf` downloads the complete Persian RTL A4 dental report. It requires authentication and clinical reader access (area owner or assigned dental clinician), plus this area's patient registration and dental referral. Reception-only staff cannot export it. Historical/ended areas are permitted. Export is read-only and can report an empty clinical record without creating one. The response is an `application/pdf` attachment named `dental-report.pdf`, with `Cache-Control: no-store` and `X-Content-Type-Options: nosniff`.

The report includes:

- Patient identity, insurance, phone, date-only Jalali birthday, age at report time, trip/area and each saved dental referral/reception visit; report and event timestamps use Jalali dates.
- Dental answers from standalone dental screening and recording clinician/time. Meaningful older dental-record screening fields remain separately labeled. No consent or imaging save is treated as a screening answer.
- A high-resolution Java2D chart matching `ToothChart.jsx` geometry, adult/primary FDI order, pastel action bands, pending hatching, all-teeth actions, image markers and a full color/status legend. Repeated actions remain separate in completed and pending detail sections, including tooth/scope, material/surfaces/canals/surgery, notes, original clinician snapshot, available specialty/field and creation/edit metadata.
- Full saved consent text, saved patient name, recorder and time, or an explicit absent state; the separate `consent.pdf` endpoint and UI action remain available.
- Dental prescriptions with dosing, quantity, notes and available dispensing details; basic-screening and retained dental external-referral forms, status dates and saved service/contact/payment follow-up when present. Historical dental forms whose definitions were removed retain their saved answers under question identifiers.
- Every saved photo, ordered by tooth and upload time with uploader/date captions, two slots per page. Photos are decoded/subsampled into bounded JPEG copies (up to 1200 × 850 pixels), preserving aspect ratio and stored originals. Missing, corrupt or foreign-record image bytes produce localized placeholders; database and PDF conversion failures still fail the request.

Internal referrals are excluded entirely from the dental PDF. Existing data does not identify their source module. Original action clinician names use their saved snapshots; specialty uses the available current `User.field`, because no historical specialty snapshot exists. No new schema or migration is required.

The dental shared header exposes a compact `دانلود گزارش کامل PDF` control on every tab, beside the dental-dashboard link. It downloads through the authenticated Axios blob client, shows pending/error states, supports retry and ignores stale patient responses. Temporary anchors and blob URLs are cleaned up. Draft consent, imaging and treatment values are not submitted by downloading.

The implementation reuses `generate_pdf.php` and its `<!--pdf-chunk-->` protocol. All saved text is escaped; page headers identify the patient/record and page footers show current/total pages. The configured PHP/mPDF runtime, bundled Persian fonts and writable temporary directory are required. Conversion exit failures, timeouts, missing files and non-PDF output propagate as errors; temporary input/output/process-log files are removed.

### Report verification

- Backend: `python3 scripts/test-backend.py -Ddental.pdf.renderDir=/tmp/dental-pdf-artifacts` runs all tests against disposable loopback MongoDB with JDK 11 and emits synthetic long adult/child HTML/PDF/chart artifacts. Coverage includes actual authenticated endpoint headers, owner/clinician versus secretary access, ended areas, registration/referral and patient/area/module isolation, repeated actions, escaping, Jalali birthday, consent absence, bounded image copies, corrupt/missing/foreign image handling and real PHP conversion failures/timeouts. The full run passed 434 tests without failures, errors or skips.
- Frontend: from `/var/www/asar`, run `CI=true npx craco test --watchAll=false --runInBand --runTestsByPath src/api/dental.test.js src/components/areaManager/parvandeh/dental/DentalReportDownload.test.jsx src/components/areaManager/parvandeh/dental/DentalModule.test.jsx` (22 passing checks). These cover the authenticated blob endpoint, all-tab report access, absence of the separate consent action, compact sizing, loader/double-click prevention, error/retry behavior, invalid payloads, stale contexts and URL cleanup.
- Isolated production build: `BUILD_PATH=/tmp/asar-dental-pdf-build npm run cbuild`. Real synthetic PDFs were checked with `pdfinfo`, `pdfimages`, `pdftotext` and raster previews, including long text and two-photo appendix pages. The build passes with existing application/tooling warnings. No live data, deployment or migrations were performed.

PDF presentation: patient/visit details use a three-column RTL grid; completed and planned actions use separate repeating-header tables with fixed column proportions. The small treatment-color legend occupies one line. Persisted UUID image IDs and recordId/bytes mapping are covered by a real Mongo-to-mPDF photo-XObject regression. Synthetic photos embed correctly; no missing-photo production cause was established.


## Dental PDF branding and attachments (2026-11-13)

Dental PDFs exclude the tooth-photo appendix and never query/decode stored DentalImage payloads. Uploads, clinical UI, image counts and tooth-chart markers remain unchanged. The first page uses separately cropped original left/right logos from the supplied reference, bundled under resources/pdf, with selectable Persian center text and a dividing rule. Crops preserve source detail/aspect ratio at modest print sizes; later pages retain the compact patient header. This supersedes earlier photo-embedding documentation.


## Standalone dental screening and report cleanup (2026-11-17)

This supersedes the 2026-11-10 screening ownership notes. Dental setup creates an independent dynamic `غربالگری دندانپزشکی` module under screening, containing a screening section and external referrals. Basic screening no longer contains the dental additions. Module/section/question IDs are generated, while persisted `semanticKey` values (`DENTAL`, `DENTAL_SCREENING`, `DENTITION`) identify clinical roles independently of display names. Setup preserves administrator-edited definitions and IDs; the module seeder retains existing dental definitions before its legacy destructive rebuild of other modules. Run the existing admin dental setup command to configure definitions, then explicitly assign standalone screening and staff to areas. No patient-answer migration or automatic assignment occurs.

The screening section targets the stored dentistry ID through the existing referral button. Referral requires destination assignment, preserves duplicate-waiting safeguards and creates a waiting referral without saving draft answers. Dentition resolution and clinical locking read database definitions and same-registration answers. Reception age remains the default. PDF reporting loads stored definitions rather than executing seed builders. The complete report retains saved consent text/name/recorder/date; the separate consent PDF endpoint and UI are removed.

Dental received rows open Parvandeh by double-click or Enter, with an explicit mobile view action. Waiting rows do not navigate, and journey/reception controls are excluded. CustomTable handlers remain optional. The first-page report header uses independently bundled logos and an exact pixel crop of the supplied center calligraphy, followed by the reference's bordered three-column patient block. Tooth photos remain excluded.

Validation (2026-11-17): complete disposable-Mongo suite passed 437 tests; final semantic-key/header rerun passed 39 tests. All 29 focused frontend tests and isolated CRACO build passed (existing repository warnings). Actual adult/child mPDF reports were generated and first-page rasters inspected under `/tmp/dental-final-pdf`. No live data, deployment or area assignment changes occurred.
