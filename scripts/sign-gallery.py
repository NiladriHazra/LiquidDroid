#!/usr/bin/env python3
"""Create the local gallery identity once, then sign verified release builds."""
import argparse
import base64
import hashlib
import os
from pathlib import Path
import re
import secrets
import stat
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
PRIVATE = ROOT / ".signing"
IDENTITY = PRIVATE / "gallery"
UNSIGNED = ROOT / "gallery/build/outputs/apk/release/gallery-release-unsigned.apk"
APK = ROOT / "build/deliverables/LiquidDroid-Gallery-arm64.apk"
PREVIEW_UNSIGNED = ROOT / "gallery/preview/build/outputs/apk/release/preview-release-unsigned.apk"
PREVIEW_APK = ROOT / "build/deliverables/LiquidDroid-Preview-arm64.apk"


def run(phase, *command):
    # Keytool diagnostics can contain sensitive details. Never forward tool output.
    result = subprocess.run(command, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                            stderr=subprocess.DEVNULL, check=False)
    if result.returncode:
        raise SystemExit(f"{phase} failed (exit {result.returncode}).")
    return result.stdout


def check_private(path, mode):
    info = path.lstat()
    if info.st_uid != os.getuid() or info.st_mode != mode:
        raise SystemExit(f"Unsafe owner, type or permissions on {path}.")
    if stat.S_ISREG(mode) and info.st_nlink != 1:
        raise SystemExit(f"Refusing a hard-linked signing file at {path}.")


def key_args(folder):
    return ("-alias", "gallery", "-keystore", folder / "gallery.p12",
            "-storetype", "PKCS12", "-storepass:file", folder / "password")


def fingerprint(keytool, folder):
    check_private(PRIVATE, stat.S_IFDIR | 0o700)
    check_private(folder, stat.S_IFDIR | 0o700)
    for filename in ("password", "gallery.p12"):
        check_private(folder / filename, stat.S_IFREG | 0o600)
    cert = run("Certificate export", keytool, "-exportcert", *key_args(folder))
    if not cert:
        raise SystemExit("Missing signing certificate.")
    return hashlib.sha256(cert).hexdigest()


def initialize(keytool):
    try:
        PRIVATE.mkdir(mode=0o700)
    except FileExistsError:
        raise SystemExit("Refusing to initialize over an existing .signing path.")
    try:
        # Stage both files under the ignored directory and publish the pair in one rename.
        with tempfile.TemporaryDirectory(dir=PRIVATE) as staging:
            folder = Path(staging)
            with (folder / "password").open("x", encoding="ascii") as password:
                password.write(secrets.token_hex(32) + "\n")
            run("Key generation", keytool, "-genkeypair", *key_args(folder),
                "-keyalg", "RSA", "-keysize", "4096", "-validity", "14610",
                "-dname", "CN=LiquidDroid Gallery", "-noprompt")
            digest = fingerprint(keytool, folder)
            folder.rename(IDENTITY)
            return digest
    finally:
        # Remove only the empty directory from our own failed initialization.
        if not any(PRIVATE.iterdir()):
            PRIVATE.rmdir()


def sign(keytool, preview=False):
    unsigned, output = (PREVIEW_UNSIGNED, PREVIEW_APK) if preview else (UNSIGNED, APK)
    if not IDENTITY.is_dir():
        raise SystemExit("Missing gallery identity. Restore the original .signing directory "
                         "for existing installations. Use --init-key only for the first release.")
    expected = fingerprint(keytool, IDENTITY)
    if not unsigned.is_file() or unsigned.resolve() != unsigned:
        module = "preview" if preview else "gallery"
        raise SystemExit(f"Build the unsigned APK with :{module}:assembleRelease at {unsigned}.")
    if not os.environ.get("ANDROID_HOME"):
        raise SystemExit("Set ANDROID_HOME to the Android SDK.")
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/37.0.0"
    align, signer = tools / "zipalign", tools / "apksigner"
    if preview:
        # Reject a stale gallery, instrumentation APK or unexpected merged permission.
        manifest = run("Preview manifest check", tools / "aapt2", "dump", "badging", unsigned)
        # AndroidX Core may merge its signature-only permission for private receivers.
        # It is app-specific and grants no system, network or device capability.
        allowed = b"uses-permission: name='dev.liquiddroid.preview.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION'"
        if (not re.search(rb"(?m)^package: name='dev\.liquiddroid\.preview' ", manifest)
                or any(line.strip() != allowed for line in manifest.splitlines() if line.startswith(b"uses-permission"))
                or re.search(rb"(?m)^(?:instrumentation|application-debuggable)", manifest)
                or not re.search(rb"(?m)^launchable-activity: name='dev\.liquiddroid\.preview\.PreviewActivity' ", manifest)
                or not re.search(rb"(?m)^native-code: 'arm64-v8a'\s*$", manifest)):
            raise SystemExit("Expected an isolated arm64 LiquidDroid preview with no platform permissions.")
        # The disposable emulator bridge uses local sockets, so checking INTERNET
        # alone cannot prove it stayed in the debug source set.
        forbidden = (b"Landroid/net/LocalServerSocket;", b"dev.liquiddroid.preview.BRIDGE",
                     b"InstrumentationRegistry", b"UiAutomation")
        with zipfile.ZipFile(unsigned) as package:
            for name in package.namelist():
                if name.endswith(".dex"):
                    code = package.read(name)
                    if any(marker in code for marker in forbidden):
                        raise SystemExit("Refusing to sign a preview containing the debug bridge or recorder.")
    if output.parent.resolve() != output.parent:
        raise SystemExit("Refusing a redirected deliverables directory.")
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as staging:
        aligned = Path(staging) / "aligned.apk"
        signed = Path(staging) / "signed.apk"
        run("APK alignment", align, "-P", "16", "4", unsigned, aligned)
        run("APK signing", signer, "sign", "--ks", IDENTITY / "gallery.p12",
            "--ks-type", "PKCS12", "--ks-key-alias", "gallery",
            "--ks-pass", f"file:{IDENTITY / 'password'}", "--v4-signing-enabled", "false",
            "--out", signed, aligned)
        run("Signed APK alignment check", align, "-c", "-P", "16", "4", signed)
        # Compare the actual X.509 certificate. Build Tools change the human-readable
        # signer prefix across versions and APK signature schemes.
        report = run("Signature verification", signer, "verify", "--print-certs-pem", signed)
        certs = re.findall(rb"-----BEGIN CERTIFICATE-----(.*?)-----END CERTIFICATE-----",
                           report, flags=re.DOTALL)
        if len(certs) != 1 or hashlib.sha256(base64.b64decode(certs[0])).hexdigest() != expected:
            raise SystemExit("APK signer does not match the gallery certificate.")
        signed.chmod(0o644)
        signed.replace(output)
    return expected


def main():
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    target = parser.add_mutually_exclusive_group()
    target.add_argument("--init-key", action="store_true",
                        help="create the first local identity without signing an APK")
    target.add_argument("--preview", action="store_true",
                        help="sign the standalone component preview with the existing gallery identity")
    args = parser.parse_args()
    os.umask(0o077)
    if not os.environ.get("JAVA_HOME"):
        raise SystemExit("Set JAVA_HOME to JDK 21.")
    jdk = Path(os.environ["JAVA_HOME"])
    if not re.search(r'^JAVA_VERSION="21[."]', (jdk / "release").read_text(), re.MULTILINE):
        raise SystemExit("JAVA_HOME must point to JDK 21.")
    keytool = jdk / "bin/keytool"
    digest = initialize(keytool) if args.init_key else sign(keytool, args.preview)
    print("Created local gallery identity." if args.init_key else f"Verified {PREVIEW_APK if args.preview else APK}")
    print(f"Certificate SHA-256 {digest}")


if __name__ == "__main__":
    try:
        main()
    except OSError as error:
        raise SystemExit(f"Signing setup failed ({error.strerror}) at {error.filename}.") from None
