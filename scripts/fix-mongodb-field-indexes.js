/**
 * Repair the 15 field-path errors audited in the local jahadi DB on 2026-12-04.
 *
 * Preview (read-only):
 *   mongosh '<connection URI selecting jahadi>' --file scripts/fix-mongodb-field-indexes.js
 * Apply (creates replacements, verifies ALL of them, then drops the old indexes):
 *   JAHADI_INDEX_FIX_MODE=apply mongosh '<connection URI selecting jahadi>' --file scripts/fix-mongodb-field-indexes.js
 *
 * Apply writes a metadata-only backup in the current directory before DB changes.
 * Override its location with JAHADI_INDEX_BACKUP=/path/to/backup.json.
 * Existing equivalent indexes are reused, making interrupted runs safe to rerun.
 * No document updates, collection drops, blanket index drops or new uniqueness rules.
 * _id, TTL, unique, partial, sparse, hidden and unknown indexes are not removed.
 * Empty legacy area_drugs and valid drugs_in_area indexes are intentionally untouched.
 * Requires mongosh; the selected database must be jahadi.
 */
(() => {
  "use strict";
  const expectedDatabase = "jahadi";
  const mode = process.env.JAHADI_INDEX_FIX_MODE || "preview";
  // BEGIN REPAIR SPECIFICATIONS
  const repairs = [
    {"collection":"drug_bookmark","oldName":"idx_user_drug","oldKey":{"userId":1,"drug_id":1},"newName":"idx_user_drug__stored_fields","newKey":{"user_id":1,"drug_id":1}},
    {"collection":"external_referral_access_for_group","oldName":"idx_group_created","oldKey":{"groupId":1,"created_at":-1},"newName":"idx_group_created__stored_fields","newKey":{"group_id":1,"created_at":-1}},
    {"collection":"external_referral_access_for_group","oldName":"idx_group_user","oldKey":{"groupId":1,"userId":1},"newName":"idx_group_user__stored_fields","newKey":{"group_id":1,"user_id":1}},
    {"collection":"external_referral_access_for_group","oldName":"idx_group_user_created","oldKey":{"groupId":1,"userId":1,"created_at":-1},"newName":"idx_group_user_created__stored_fields","newKey":{"group_id":1,"user_id":1,"created_at":-1}},
    {"collection":"external_referral_service","oldName":"idx_patient_area_form","oldKey":{"patientId":1,"areaId":1,"formId":1},"newName":"idx_patient_area_form__stored_fields","newKey":{"patient_id":1,"area_id":1,"form_id":1}},
    {"collection":"patient_drug","oldName":"areaId_1_drug_id_1_created_at_-1","oldKey":{"areaId":1,"drug_id":1,"created_at":-1},"newName":"areaId_1_drug_id_1_created_at_-1__stored_fields","newKey":{"area_id":1,"drug_id":1,"created_at":-1}},
    {"collection":"patient_drug","oldName":"areaId_1_patient_id_1_module_id_1_doctor_id_1_created_at_-1","oldKey":{"areaId":1,"patient_id":1,"module_id":1,"doctor_id":1,"created_at":-1},"newName":"areaId_1_patient_id_1_module_id_1_doctor_id_1_created_at_-1__stored_fields","newKey":{"area_id":1,"patient_id":1,"module_id":1,"doctor_id":1,"created_at":-1}},
    {"collection":"patient_drug","oldName":"idx_time_filters","oldKey":{"areaId":1,"created_at":-1,"give_at":-1},"newName":"idx_time_filters__stored_fields","newKey":{"area_id":1,"created_at":-1,"give_at":-1}},
    {"collection":"patients_in_area","oldName":"idx_area_patient","oldKey":{"areaId":1,"patient_id":1},"newName":"idx_area_patient__stored_fields","newKey":{"area_id":1,"patient_id":1}},
    {"collection":"patients_in_area","oldName":"idx_area_referrals_module","oldKey":{"areaId":1,"referrals.moduleId":1},"newName":"idx_area_referrals_module__stored_fields","newKey":{"area_id":1,"referrals.module_id":1}},
    {"collection":"patients_in_area","oldName":"idx_area_trained_created","oldKey":{"areaId":1,"trained":1,"created_at":-1},"newName":"idx_area_trained_created__stored_fields","newKey":{"area_id":1,"trained":1,"created_at":-1}},
    {"collection":"trip","oldName":"idx_area_owner","oldKey":{"areas.id":1,"areas.ownerId":1},"newName":"idx_area_owner__stored_fields","newKey":{"areas._id":1,"areas.owner_id":1}},
    {"collection":"trip","oldName":"idx_group_id","oldKey":{"groupsWithAccess.groupId":1,"_id":1},"newName":"idx_group_id__stored_fields","newKey":{"groups_with_access.group_id":1,"_id":1}},
    {"collection":"trip","oldName":"idx_start_end","oldKey":{"startAt":1,"endAt":1},"newName":"idx_start_end__stored_fields","newKey":{"start_at":1,"end_at":1}},
    {"collection":"ware_house_access_for_group","oldName":"idx_group_user","oldKey":{"groupId":1,"userId":1},"newName":"idx_group_user__stored_fields","newKey":{"group_id":1,"user_id":1}}
  ];
  // END REPAIR SPECIFICATIONS

  const fail = (message) => { throw new Error(message); };
  const sameKey = (left, right) => {
    const a = Object.entries(left || {}), b = Object.entries(right || {});
    return a.length === b.length && a.every(([key, value], i) => key === b[i][0] && value === b[i][1]);
  };
  const ordinaryIndex = (index) => !index.unique && !index.sparse && !index.hidden
    && !index.partialFilterExpression && index.expireAfterSeconds === undefined && !index.collation
    && !index.prepareUnique && !index.wildcardProjection && !index.buildUUID
    && Object.values(index.key).every(value => value === 1 || value === -1);
  const assertOldIndex = (repair, index) => {
    if (!sameKey(index.key, repair.oldKey) || !ordinaryIndex(index)) {
      fail(`Definition/options changed for ${repair.collection}.${repair.oldName}; no automatic replacement.`);
    }
  };
  const fieldExists = (collection, field) => collection.find({[field]: {$exists: true}}, {_id: 1})
    .limit(1).maxTimeMS(10000).hasNext();

  try {
    if (!["preview", "apply"].includes(mode)) fail("JAHADI_INDEX_FIX_MODE must be preview or apply.");
    if (db.getName() !== expectedDatabase) fail(`Select ${expectedDatabase} explicitly; current database is ${db.getName()}.`);
    const inventory = db.getCollectionInfos({}, {nameOnly: true}).filter(info => info.type !== "view")
      .map(info => ({collection: info.name, indexes: db.getCollection(info.name).getIndexes()}));
    const byCollection = new Map(inventory.map(item => [item.collection, item.indexes]));
    const plan = [];
    const presenceCache = new Map();
    const exists = (name, field) => {
      const cacheKey = `${name}:${field}`;
      if (!presenceCache.has(cacheKey)) presenceCache.set(cacheKey, fieldExists(db.getCollection(name), field));
      return presenceCache.get(cacheKey);
    };

    // Finish every definition/data check before creating or dropping anything.
    for (const repair of repairs) {
      const indexes = byCollection.get(repair.collection);
      if (!indexes) continue;
      const oldIndex = indexes.find(index => index.name === repair.oldName);
      if (!oldIndex) continue; // Already repaired, or absent in this deployment.
      assertOldIndex(repair, oldIndex);
      const collection = db.getCollection(repair.collection);
      const hasDocuments = collection.find({}, {_id: 1}).limit(1).maxTimeMS(10000).hasNext();
      const oldFields = Object.keys(repair.oldKey), newFields = Object.keys(repair.newKey);
      for (let i = 0; i < oldFields.length; i++) {
        if (oldFields[i] === newFields[i]) continue;
        if (exists(repair.collection, oldFields[i])) {
          fail(`Stored alias ${repair.collection}.${oldFields[i]} exists; review mixed schemas before removing its index.`);
        }
        if (hasDocuments && !exists(repair.collection, newFields[i])) {
          fail(`Expected stored field ${repair.collection}.${newFields[i]} is absent; review schema before replacing indexes.`);
        }
      }
      const namedReplacement = indexes.find(index => index.name === repair.newName);
      if (namedReplacement && (!sameKey(namedReplacement.key, repair.newKey) || !ordinaryIndex(namedReplacement))) {
        fail(`Replacement name ${repair.collection}.${repair.newName} is occupied by a different definition/options.`);
      }
      const equivalent = indexes.find(index => sameKey(index.key, repair.newKey) && ordinaryIndex(index));
      plan.push({...repair, targetName: equivalent ? equivalent.name : repair.newName, create: !equivalent});
    }

    print(`Database=${db.getName()} mode=${mode} replacements=${plan.length}`);
    for (const repair of plan) {
      print(`${repair.collection}.${repair.oldName}: ${JSON.stringify(repair.oldKey)} -> ${JSON.stringify(repair.newKey)} (${repair.create ? "create" : "reuse"} ${repair.targetName})`);
    }
    if (mode === "preview") {
      print("PREVIEW ONLY: no database changes. Use JAHADI_INDEX_FIX_MODE=apply to execute this checked plan.");
      return;
    }
    if (!plan.length) {
      print("No matching incorrect indexes remain; nothing to change.");
      return;
    }

    const fs = require("fs"), path = require("path");
    const backupPath = path.resolve(process.env.JAHADI_INDEX_BACKUP
      || `jahadi-indexes-before-${new Date().toISOString().replace(/[:.]/g, "-")}.json`);
    fs.writeFileSync(backupPath, EJSON.stringify({database: db.getName(), version: db.version(),
      capturedAt: new Date(), collections: inventory, plan}, null, 2), {flag: "wx", mode: 0o600});
    print(`Index-definition backup: ${backupPath}`);

    // No original index is dropped until ALL replacements are ready.
    for (const repair of plan) {
      if (repair.create) {
        db.getCollection(repair.collection).createIndex(repair.newKey, {name: repair.targetName});
        print(`CREATED ${repair.collection}.${repair.targetName}`);
      }
    }
    for (const repair of plan) {
      const indexes = db.getCollection(repair.collection).getIndexes();
      const replacement = indexes.find(index => index.name === repair.targetName);
      if (!replacement || !sameKey(replacement.key, repair.newKey) || !ordinaryIndex(replacement)) {
        fail(`Replacement verification failed for ${repair.collection}.${repair.targetName}; no drop phase started.`);
      }
      const oldIndex = indexes.find(index => index.name === repair.oldName);
      if (oldIndex) assertOldIndex(repair, oldIndex);
    }
    for (const repair of plan) {
      const collection = db.getCollection(repair.collection);
      const oldIndex = collection.getIndexes().find(index => index.name === repair.oldName);
      if (oldIndex) {
        assertOldIndex(repair, oldIndex);
        collection.dropIndex(repair.oldName);
        print(`DROPPED ${repair.collection}.${repair.oldName}`);
      }
    }
    print(`APPLIED ${plan.length} replacements. Documents, unrelated indexes and existing constraints are unchanged.`);
  } catch (error) {
    // Avoid printing documents or key values from MongoDB error payloads.
    const detail = error.codeName || (error.code !== undefined ? `MongoDB code ${error.code}` : error.message);
    print(`INDEX REPAIR STOPPED: ${detail}`);
    throw new Error("Index repair stopped; no remaining operations were executed. Check the preceding message and metadata backup.");
  }
})();
