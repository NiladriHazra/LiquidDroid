//! Compile the pinned Blood package. Keep compiler caches out of the source tree.
use std::{env, fs, path::PathBuf, process::Command};

fn main() {
    println!("cargo:rerun-if-changed=app.manifest");
    println!("cargo:rerun-if-changed=glass.rc");
    if env::var("TARGET").unwrap().ends_with("-windows-msvc")
        && env::var("HOST").unwrap().contains("windows")
    {
        // Set DPI awareness before the first HWND, COM object or test starts.
        // MSVC supplies its default asInvoker UAC declaration.
        let manifest =
            PathBuf::from(env::var_os("CARGO_MANIFEST_DIR").unwrap()).join("app.manifest");
        println!("cargo:rustc-link-arg=/MANIFEST:EMBED");
        println!("cargo:rustc-link-arg=/MANIFESTINPUT:{}", manifest.display());
        let res = PathBuf::from(env::var_os("OUT_DIR").unwrap()).join("glass.res");
        let status = Command::new("rc.exe")
            .args(["/nologo", "/fo"])
            .arg(&res)
            .arg("glass.rc")
            .status()
            .expect("Use the Visual Studio developer shell with Windows SDK tools");
        assert!(status.success(), "Could not compile the native dialog");
        println!("cargo:rustc-link-arg={}", res.display());
    }
    println!("cargo:rerun-if-changed=blood/motion");
    println!("cargo:rerun-if-env-changed=BLOOD");
    println!("cargo:rerun-if-env-changed=BLOOD_CPU");
    if env::var_os("CARGO_FEATURE_BLOOD").is_none() {
        return;
    }
    let target = env::var("TARGET").unwrap();
    let host = env::var("HOST").unwrap();
    let out = PathBuf::from(env::var_os("OUT_DIR").unwrap());
    let windows = target.contains("windows");
    if windows && !host.contains("windows") {
        // Cross-check the Win32 ABI on other hosts. Distribution builds run on
        // Windows, where Blood can use the Windows SDK and clang-cl toolchain.
        println!(
            "cargo:warning=Cross-build only. Copy the Windows-built liquid_motion.dll next to the executable to enable Blood."
        );
        return;
    }
    if !windows && target != host {
        panic!("Build the optional Blood static library on the matching host");
    }
    let compiler = env::var_os("BLOOD").unwrap_or_else(|| "blood".into());
    let library = out.join(if windows {
        "liquid_motion.dll"
    } else {
        "libliquid_motion.a"
    });
    let mut cmd = Command::new(compiler);
    cmd.current_dir("blood/motion")
        .arg("--db")
        .arg(out.join("motion-cache"))
        .args([
            "build",
            "liquid_motion",
            "--release",
            "--emit",
            if windows { "cdylib" } else { "staticlib" },
        ])
        .arg("--emit-header")
        .arg(out.join("liquid_motion.h"))
        .arg("-o")
        .arg(&library);
    if windows {
        assert!(
            target.starts_with("x86_64"),
            "Use the Windows x64 toolchain"
        );
        cmd.env("BLOOD_CPU", "x86-64")
            .args(["--target", "windows-x64"]);
    }
    let result = cmd
        .output()
        .expect("Supply the absolute path to Blood 0.0.25 in BLOOD");
    assert!(
        result.status.success(),
        "{}\n{}",
        String::from_utf8_lossy(&result.stdout),
        String::from_utf8_lossy(&result.stderr)
    );
    let header = fs::read_to_string(out.join("liquid_motion.h")).expect("Read Blood C interface");
    assert!(
        header.contains("int32_t liquid_sheen_v1(float cursor, float *out_ptr, size_t out_len)")
            && header.contains("int32_t liquid_optics_v1(float *out_ptr, size_t out_len)"),
        "Unexpected motion ABI. Verify the compiler version and the generated header."
    );
    if windows {
        let profile = out.ancestors().nth(3).expect("Cargo profile directory");
        // Rust binaries and their test harnesses run from different folders.
        for dir in [profile.to_path_buf(), profile.join("deps")] {
            fs::create_dir_all(&dir).expect("Create target directory");
            fs::copy(&library, dir.join("liquid_motion.dll")).expect("Place Blood beside the host");
        }
    } else {
        println!("cargo:rustc-link-search=native={}", out.display());
        println!("cargo:rustc-link-lib=static=liquid_motion");
    }
}
