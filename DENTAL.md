# Dental module

The dental module has dedicated clinical storage and an SVG tooth chart. Existing dynamic modules are unchanged. Fingerprints, true 3D rotation, mixed dentition, and imaging-device integration are excluded.

## Activation

1. Deploy the coordinated backend and frontend changes through the normal release process.
2. As an administrator, call `POST /api/admin/module/setupDental` once. Repeating it returns the same definition. It does not attach the module to any area or change existing definitions.
3. Add `دندانپزشکی` through the existing area configuration screen and assign responsible staff and secretaries normally.
4. Register/refer/receive patients with the existing workflow. Open the dental patient tab for screening, consent, examination images, and treatment. The dental sidebar has one entry to `/dental-dashboard?areaId=…&moduleId=…`. Old dental `/module?<moduleId>?<tab>` bookmarks redirect there; other modules keep their generic queues.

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
