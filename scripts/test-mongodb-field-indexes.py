#!/usr/bin/env python3
"""Exercise the index repair script only against a fresh loopback-only MongoDB."""

import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import tempfile
import time


ROOT = Path(__file__).resolve().parents[1]
SCRIPT = ROOT / "scripts/fix-mongodb-field-indexes.js"
SPECIFICATIONS = json.loads(re.search(
    r"const repairs = (\[.*?\]);", SCRIPT.read_text(), re.DOTALL
).group(1))


def main():
    mongod, mongosh = shutil.which("mongod"), shutil.which("mongosh")
    if not mongod or not mongosh:
        raise RuntimeError("Install mongod and mongosh to run disposable integration checks.")
    with tempfile.TemporaryDirectory(prefix="jahadi-index-tests-") as temporary:
        temporary = Path(temporary)
        with socket.socket() as probe:
            probe.bind(("127.0.0.1", 0))
            port = probe.getsockname()[1]
        assert port != 27017
        mongo = subprocess.Popen([
            mongod, "--dbpath", str(temporary), "--bind_ip", "127.0.0.1",
            "--port", str(port), "--nounixsocket", "--logpath", str(temporary / "mongo.log"),
        ], stdout=subprocess.DEVNULL, stderr=subprocess.STDOUT)
        try:
            for attempt in range(100):
                try:
                    with socket.create_connection(("127.0.0.1", port), timeout=.1):
                        break
                except OSError:
                    if mongo.poll() is not None or attempt == 99:
                        raise RuntimeError("Disposable MongoDB failed to start.")
                    time.sleep(.1)
            uri = f"mongodb://127.0.0.1:{port}/jahadi?serverSelectionTimeoutMS=3000"

            def shell(code, database_uri=uri):
                return subprocess.run([mongosh, database_uri, "--quiet", "--eval", code],
                                      check=True, capture_output=True, text=True).stdout.strip()

            def inventory():
                return json.loads(shell("print(EJSON.stringify(db.getCollectionInfos({}, {nameOnly:true})"
                    ".filter(c=>c.type!=='view').sort((a,b)=>a.name.localeCompare(b.name))"
                    ".map(c=>({name:c.name,indexes:db.getCollection(c.name).getIndexes()"
                    ".sort((a,b)=>a.name.localeCompare(b.name)),count:db.getCollection(c.name).countDocuments({})}))));"))

            def seed(extra=""):
                # This database is always on the newly started disposable port.
                shell("db.dropDatabase(); const repairs=" + json.dumps(SPECIFICATIONS) + ";" + """
                    const id=()=>new ObjectId(), now=new Date();
                    const fixtures={
                      drug_bookmark:{user_id:id(),drug_id:id()},
                      external_referral_access_for_group:{group_id:id(),user_id:id(),created_at:now},
                      external_referral_service:{patient_id:id(),area_id:id(),form_id:id()},
                      patient_drug:{area_id:id(),patient_id:id(),module_id:id(),doctor_id:id(),drug_id:id(),created_at:now,give_at:now},
                      patients_in_area:{area_id:id(),patient_id:id(),referrals:[{module_id:id()}],trained:true,created_at:now},
                      trip:{areas:[{_id:id(),owner_id:id()}],groups_with_access:[{group_id:id()}],start_at:now,end_at:now},
                      ware_house_access_for_group:{group_id:id(),user_id:id()}
                    };
                    for(const [collection,fixture] of Object.entries(fixtures)) db.getCollection(collection).insertOne(fixture);
                    for(const repair of repairs) db.getCollection(repair.collection).createIndex(repair.oldKey,{name:repair.oldName});
                    db.user.createIndex({NID:1},{name:'NID_1',unique:true});
                    db.portal_challenges.createIndex({expireAt:1},{name:'expireAt_1',expireAfterSeconds:0});
                    db.portal_receipts.createIndex({accountId:1,registrationId:1,moduleId:1,approvedAt:1});
                    db.extra_indexes.createIndex({field:1},{name:'keep_sparse',sparse:true});
                    db.extra_indexes.createIndex({other:1},{name:'keep_partial',partialFilterExpression:{enabled:true}});
                    db.extra_indexes.createIndex({hidden:1},{name:'keep_hidden',hidden:true});
                    db.area_drugs.createIndex({areaId:1,drug_id:1},{name:'idx_area_drug',unique:true});
                    db.area_drugs.createIndex({areaId:1,reminder:1},{name:'idx_area_reminder',sparse:true});
                """ + extra)

            def repair(mode="preview", expect_success=True, database_uri=uri):
                env = os.environ.copy()
                env["JAHADI_INDEX_FIX_MODE"] = mode
                backup = temporary / ("backup-" + str(time.time_ns()) + ".json")
                env["JAHADI_INDEX_BACKUP"] = str(backup)
                result = subprocess.run([mongosh, database_uri, "--quiet", "--file", str(SCRIPT)],
                                        cwd=ROOT, env=env, capture_output=True, text=True)
                assert (result.returncode == 0) == expect_success, result.stdout + result.stderr
                return result, backup

            def assert_originals_present():
                by_name = {c["name"]: c for c in inventory()}
                for spec in SPECIFICATIONS:
                    assert any(i["name"] == spec["oldName"] for i in by_name[spec["collection"]]["indexes"])

            seed("db.drug_bookmark.createIndex({user_id:1,drug_id:1},{name:'preexisting_correct'});")
            before = inventory()
            result, backup = repair()
            assert "replacements=15" in result.stdout and "reuse preexisting_correct" in result.stdout
            assert inventory() == before and not backup.exists()
            print("PASS preview has no mutations and identifies all 15 repairs")

            result, backup = repair("apply")
            saved = json.loads(backup.read_text())
            assert saved["database"] == "jahadi" and len(saved["plan"]) == 15
            after = inventory()
            before_by_name, after_by_name = ({c["name"]: c for c in rows} for rows in (before, after))
            for spec in SPECIFICATIONS:
                indexes = after_by_name[spec["collection"]]["indexes"]
                assert not any(i["name"] == spec["oldName"] for i in indexes)
                assert any(list(i["key"].items()) == list(spec["newKey"].items()) for i in indexes)
            for collection, previous in before_by_name.items():
                current = after_by_name[collection]
                assert current["count"] == previous["count"]
                removed = {s["oldName"] for s in SPECIFICATIONS if s["collection"] == collection}
                for index in previous["indexes"]:
                    if index["name"] not in removed:
                        assert index in current["indexes"], (collection, index["name"])
            print("PASS apply repairs all fields, reuses equivalent index, preserves documents/protected indexes, writes backup")

            repair("apply")
            assert inventory() == after
            print("PASS second apply is idempotent")

            seed("db.patients_in_area.updateOne({},{$set:{areaId:new ObjectId()}});")
            before = inventory()
            repair("apply", expect_success=False)
            assert inventory() == before
            print("PASS mixed-schema guard stops all writes")

            seed("db.drug_bookmark.dropIndex('idx_user_drug'); db.drug_bookmark.createIndex({userId:1,drug_id:1},{name:'idx_user_drug',unique:true});")
            before = inventory()
            repair("apply", expect_success=False)
            assert inventory() == before
            print("PASS changed uniqueness guard stops all writes")

            seed("db.ware_house_access_for_group.createIndex({unexpected:1},{name:'idx_group_user__stored_fields'});")
            before = inventory()
            repair("apply", expect_success=False)
            assert inventory() == before
            print("PASS late replacement-name conflict is found before any creation")

            seed("db.trip.updateOne({},{$set:{start_at:[new Date(),new Date()],end_at:[new Date(),new Date()]}});")
            repair("apply", expect_success=False)
            assert_originals_present()
            print("PASS create failure drops no original index")

            before = inventory()
            repair("apply", expect_success=False, database_uri=uri.replace("/jahadi?", "/not_jahadi?"))
            repair("invalid", expect_success=False)
            assert inventory() == before
            print("PASS wrong database and invalid mode are rejected without writes")
            print("All 8 disposable MongoDB index-repair checks passed.")
        finally:
            mongo.terminate()
            try:
                mongo.wait(timeout=15)
            except subprocess.TimeoutExpired:
                mongo.kill()
                mongo.wait()


if __name__ == "__main__":
    main()
