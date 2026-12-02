#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p .tools/downloads .tools/sdk
python3 - <<'PY'
import csv,io,urllib.request,hashlib,pathlib,zipfile
root=pathlib.Path('.tools')
rows=list(csv.DictReader(io.StringIO(urllib.request.urlopen('https://maven.myket.ir/sdk-archives.csv',timeout=60).read().decode('utf-8-sig'))))
packages={'cmdline-tools;latest':'commandlinetools-linux-16111833_latest.zip','platforms;android-36':'platform-36_r02.zip','build-tools;36.0.0':'build-tools_r36_linux.zip','platform-tools':'platform-tools_r37.0.3-linux.zip'}
for package,name in packages.items():
 row=next(r for r in rows if r['package_path']==package and r['archive_url']==name)
 dest=root/'downloads'/name
 if not dest.exists():
  print('Downloading',name,flush=True)
  with urllib.request.urlopen('https://maven.myket.ir/android-sdk/'+name,timeout=120) as response, dest.open('wb') as f:
   import shutil;shutil.copyfileobj(response,f)
 if hashlib.sha1(dest.read_bytes()).hexdigest()!=row['archive_checksum']:raise SystemExit('Catalog checksum mismatch: '+name)
 target=root/'sdk'/('cmdline-tools/latest' if package.startswith('cmdline') else package.replace(';','/'))
 if package=='platforms;android-36':target=root/'sdk/platforms/android-36'
 target.mkdir(parents=True,exist_ok=True)
 with zipfile.ZipFile(dest) as z:
  for entry in z.infolist():
   parts=pathlib.PurePosixPath(entry.filename).parts[1:]
   if not parts:continue
   path=target.joinpath(*parts)
   if '..' in parts:raise SystemExit('Unsafe archive')
   if entry.is_dir():path.mkdir(parents=True,exist_ok=True)
   else:
    path.parent.mkdir(parents=True,exist_ok=True);path.write_bytes(z.read(entry));path.chmod((entry.external_attr>>16)&0o777 or 0o644)
print('SDK extracted. Checksums checked against Myket catalog; independently compare upstream hashes before production use.')
PY
printf 'sdk.dir=%s/.tools/sdk\n' "$PWD" > local.properties
if [ ! -f .tools/downloads/gradle-8.13-bin.zip ]; then
 curl -fL --retry 2 'https://maven.myket.ir/gradle/distributions/gradle-8.13-bin.zip' -o .tools/downloads/gradle-8.13-bin.zip
fi
printf '%s  %s\n' '20f1b1176237254a6fc204d8434196fa11a4cfb387567519c61556e8710aed78' '.tools/downloads/gradle-8.13-bin.zip' | sha256sum -c -
if [ ! -d .tools/gradle-8.13 ]; then unzip -q .tools/downloads/gradle-8.13-bin.zip -d .tools; fi
echo 'Read and accept the Android SDK licenses using .tools/sdk/cmdline-tools/latest/bin/sdkmanager --licenses before building.'
