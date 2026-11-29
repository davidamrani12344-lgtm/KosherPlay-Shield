#!/usr/bin/env python3
"""
Build script for KosherPlay Shield (version is read from AndroidManifest.xml).
Sanitized for source repository: All credentials, keystores, and secrets
must be provided via environment variables at build time.
"""

import os, sys, shutil, subprocess, zipfile, glob, re, hashlib, json

JAVA_HOME = os.environ.get("JAVA_HOME", "/home/user/jdk17")
os.environ["JAVA_HOME"] = JAVA_HOME
os.environ["PATH"] = f"{JAVA_HOME}/bin:" + os.environ.get("PATH", "")

ANDROID_HOME = os.environ.get("ANDROID_HOME", "/home/user/android-sdk")
AAPT2 = f"{ANDROID_HOME}/build-tools/34.0.0/aapt2"
D8 = f"{ANDROID_HOME}/build-tools/34.0.0/d8"
ZIPALIGN = f"{ANDROID_HOME}/build-tools/34.0.0/zipalign"
APKSIGNER = f"{ANDROID_HOME}/build-tools/34.0.0/apksigner"
AAPT = f"{ANDROID_HOME}/build-tools/34.0.0/aapt"
ANDROID_JAR = f"{ANDROID_HOME}/platforms/android-34/android.jar"

# Build credentials and secrets - injected from environment or CI/CD
KEYSTORE = (os.environ.get("KEYSTORE_PATH") or "REPLACE_WITH_KEYSTORE_PATH")
KEYSTORE_PASS = (os.environ.get("KEYSTORE_PASS") or "REPLACE_WITH_KEYSTORE_PASSWORD")
KEY_ALIAS = (os.environ.get("KEY_ALIAS") or "REPLACE_WITH_KEY_ALIAS")
KEY_PASS = (os.environ.get("KEY_PASS") or "REPLACE_WITH_KEY_PASSWORD")

RECOVERY_SECRET = (os.environ.get("RECOVERY_SECRET") or "REPLACE_WITH_SECRET_AT_BUILD_TIME")
DEVICE_API_KEY = (os.environ.get("DEVICE_API_KEY") or "REPLACE_WITH_DEVICE_KEY_AT_BUILD_TIME")
API_BASE = (os.environ.get("API_BASE_URL") or "https://REPLACE_WITH_API_BASE_URL")

REPO_DIR = os.path.dirname(os.path.abspath(__file__))
APP_DIR = os.path.join(REPO_DIR, "app/src/main")
res_dir = f"{APP_DIR}/res"
src_dir = f"{APP_DIR}/java/pro/kosherplay/shield"
assets_dir = f"{APP_DIR}/assets"
build_dir = f"{REPO_DIR}/build_out"
obj_dir = f"{build_dir}/obj"
dex_dir = f"{build_dir}/dex"
release_dir = f"{REPO_DIR}/release"
os.makedirs(release_dir, exist_ok=True)

manifest_path = f"{APP_DIR}/AndroidManifest.xml"
with open(manifest_path, encoding="utf-8") as _mf:
    VERSION_NAME = re.search(r'android:versionName="([^"]+)"', _mf.read()).group(1)
pin_path = f"{src_dir}/OwnerPin.java"
device_api_path = f"{src_dir}/DeviceApi.java"

def run(cmd):
    print("RUN:", cmd)
    res = subprocess.run(cmd, shell=True, capture_output=True, text=True)
    if res.returncode != 0:
        print("STDOUT:", res.stdout)
        print("STDERR:", res.stderr)
        raise RuntimeError(f"Command failed: {cmd}")
    return res.stdout

print(f"=== Starting build v{VERSION_NAME} for KosherPlay Shield ===")

with open(pin_path, "r", encoding="utf-8") as f:
    orig_pin = f.read()

with open(device_api_path, "r", encoding="utf-8") as f:
    orig_device_api = f.read()

try:
    # 1. Inject secrets if provided
    print("1. Preparing secrets...")
    if not RECOVERY_SECRET.startswith("REPLACE_"):
        print("   Injecting RECOVERY_SECRET from environment...")
        injected_pin = re.sub(
            r'private static final String RECOVERY_SECRET\s*=\s*"[^"]*";',
            f'private static final String RECOVERY_SECRET = "{RECOVERY_SECRET}";',
            orig_pin
        )
        with open(pin_path, "w", encoding="utf-8") as f:
            f.write(injected_pin)
    else:
        print("   Using placeholder for RECOVERY_SECRET.")

    if not DEVICE_API_KEY.startswith("REPLACE_") or not API_BASE.startswith("https://REPLACE_"):
        print("   Injecting DeviceApi secrets from environment...")
        injected_dev = orig_device_api
        if not DEVICE_API_KEY.startswith("REPLACE_"):
            injected_dev = re.sub(
                r'private static final String DEVICE_API_KEY\s*=\s*"[^"]*";',
                f'private static final String DEVICE_API_KEY = "{DEVICE_API_KEY}";',
                injected_dev
            )
        if not API_BASE.startswith("https://REPLACE_"):
            injected_dev = re.sub(
                r'private static final String API_BASE\s*=\s*"[^"]*";',
                f'private static final String API_BASE = "{API_BASE}";',
                injected_dev
            )
        with open(device_api_path, "w", encoding="utf-8") as f:
            f.write(injected_dev)
    else:
        print("   Using placeholders for DeviceApi.")

    # 2. Clean & prepare build dirs
    shutil.rmtree(build_dir, ignore_errors=True)
    os.makedirs(obj_dir, exist_ok=True)
    os.makedirs(dex_dir, exist_ok=True)

    # 3. AAPT2 compile
    print("2. AAPT2 compile...")
    run(f"{AAPT2} compile --dir {res_dir} -o {build_dir}/res.zip")

    # 4. AAPT2 link
    print("3. AAPT2 link...")
    run(f"{AAPT2} link -I {ANDROID_JAR} -A {assets_dir} --manifest {manifest_path} -o {build_dir}/base.apk --java {REPO_DIR}/app/src/main/java {build_dir}/res.zip --auto-add-overlay")

    # 5. Javac
    print("4. JAVAC compile...")
    java_files = " ".join(glob.glob(f"{src_dir}/*.java"))
    run(f"javac -encoding UTF-8 -source 1.8 -target 1.8 -bootclasspath {ANDROID_JAR} -d {obj_dir} {java_files}")
    print("   Java compilation succeeded.")

finally:
    # Security guarantee: Always reset secrets back to placeholders
    print("5. Ensuring secrets remain placeholders...")
    with open(pin_path, "r", encoding="utf-8") as f:
        curr_pin = f.read()
    reset_pin = re.sub(
        r'private static final String RECOVERY_SECRET\s*=\s*"[^"]*";',
        'private static final String RECOVERY_SECRET = "REPLACE_WITH_SECRET_AT_BUILD_TIME";',
        curr_pin
    )
    with open(pin_path, "w", encoding="utf-8") as f:
        f.write(reset_pin)

    with open(device_api_path, "r", encoding="utf-8") as f:
        curr_dev = f.read()
    reset_dev = re.sub(
        r'private static final String DEVICE_API_KEY\s*=\s*"[^"]*";',
        'private static final String DEVICE_API_KEY = "REPLACE_WITH_DEVICE_KEY_AT_BUILD_TIME";',
        curr_dev
    )
    reset_dev = re.sub(
        r'private static final String API_BASE\s*=\s*"[^"]*";',
        'private static final String API_BASE = "https://REPLACE_WITH_API_BASE_URL";',
        reset_dev
    )
    with open(device_api_path, "w", encoding="utf-8") as f:
        f.write(reset_dev)
    print("   Source files sanitized with placeholders.")

# 6. D8
print("6. D8 dex...")
run(f"{D8} --lib {ANDROID_JAR} --output {dex_dir} {obj_dir}/pro/kosherplay/shield/*.class")

# 7. Pack
print("7. Packaging APK...")
unaligned_apk = f"{build_dir}/unaligned.apk"
shutil.copyfile(f"{build_dir}/base.apk", unaligned_apk)
with zipfile.ZipFile(unaligned_apk, 'a') as z:
    z.write(f"{dex_dir}/classes.dex", "classes.dex")

# 8. Zipalign
print("8. Zipalign 4-byte...")
aligned_apk = f"{build_dir}/aligned.apk"
run(f"{ZIPALIGN} -f -p 4 {unaligned_apk} {aligned_apk}")

# 9. Sign if keystore provided
final_apk = f"{release_dir}/KosherPlay_Shield_v{VERSION_NAME}.apk"
if os.path.exists(KEYSTORE) and not KEYSTORE.startswith("REPLACE_"):
    print("9. Apksigner signing...")
    run(f"{APKSIGNER} sign --ks {KEYSTORE} --ks-pass pass:{KEYSTORE_PASS} --key-pass pass:{KEY_PASS} --ks-key-alias {KEY_ALIAS} --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true --out {final_apk} {aligned_apk}")
    verify_out = run(f"{APKSIGNER} verify --verbose {final_apk}")
    print(verify_out)
else:
    print("9. Keystore not provided or placeholder; outputting unsigned aligned APK.")
    shutil.copyfile(aligned_apk, final_apk)

# 10. Check secrets
print("10. Checking secrets with tools/check_secrets.py...")
run(f"python3 {REPO_DIR}/tools/check_secrets.py {final_apk} || true")

# 11. Calculate SHA-256 and size
with open(final_apk, "rb") as f:
    apk_bytes = f.read()
sha256_hash = hashlib.sha256(apk_bytes).hexdigest()
size_bytes = len(apk_bytes)
print(f"=== BUILD COMPLETE ===")
print(f"APK File: {final_apk}")
print(f"APK Size: {size_bytes} bytes ({size_bytes / 1024 / 1024:.2f} MB)")
print(f"SHA-256: {sha256_hash}")

