#!/usr/bin/env bash
# Orange PS1 — núcleo PCSX ReARMed (libretro, GPL-2.0)
# Fuente: https://github.com/libretro/pcsx_rearmed
# Requiere JDK 17, Android SDK 35/build-tools 35 y NDK r26.
set -euo pipefail
cd "$(dirname "$0")"; ROOT="$PWD"; WORK="${WORK:-$ROOT/.build}"; mkdir -p "$WORK"
export JAVA_HOME="${JAVA_HOME:-$HOME/jdk17}"; export PATH="$JAVA_HOME/bin:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$HOME/workspace/android-ndk-r26d}"
ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64 x86}"

if [ ! -d "$WORK/pcsx/.git" ]; then
  git clone --depth 1 https://github.com/libretro/pcsx_rearmed.git "$WORK/pcsx"
fi
echo "PCSX ReARMed $(git -C "$WORK/pcsx" rev-parse HEAD)"
cp "$WORK/pcsx/COPYING" app/src/main/assets/LICENSE-PCSX-ReARMed.txt

# Parche Orange (v1.12.4): abrir /proc/self/fd/N con dup() en vez de
# reabrir la ruta. En Android, un descriptor SAF de la tarjeta SD no se
# puede reabrir por /proc/self/fd/N (el permiso es del proveedor, no de
# la app) y el CUE multitrack "sin copiar" fallaba al cargar aunque las
# pistas estuvieran enlazadas. dup() reutiliza el descriptor ya concedido.
python3 - "$WORK/pcsx/deps/libretro-common/vfs/vfs_implementation.c" <<'PYEOF'
import pathlib, sys
p = pathlib.Path(sys.argv[1]); s = p.read_text()
if "orange_dup_fd" in s:
    if "*endp == '" + chr(0) + "'" in s:
        p.write_text(s.replace("*endp == '" + chr(0) + "'", "*endp == 0"))
        print("parche dup(fd) ya aplicado (NUL corregido)")
    else:
        print("parche dup(fd) ya aplicado")
else:
    old = """         default:
            if (!(fp = (FILE*)fopen_utf8(path, mode_str)))"""
    new = """         default:
            fp = NULL;
#if !defined(_WIN32)
            /* Orange PS1: /proc/self/fd/N -> dup() del descriptor SAF */
            if (path && mode == RETRO_VFS_FILE_ACCESS_READ
                  && strncmp(path, "/proc/self/fd/", 14) == 0) {
               char *endp = NULL;
               long orange_fd = strtol(path + 14, &endp, 10);
               if (endp && *endp == 0 && orange_fd >= 0) {
                  int orange_dup_fd = dup((int)orange_fd);
                  if (orange_dup_fd >= 0) {
                     lseek(orange_dup_fd, 0, SEEK_SET);
                     fp = fdopen(orange_dup_fd, mode_str);
                     if (!fp)
                        close(orange_dup_fd);
                  }
               }
            }
#endif
            if (!fp && !(fp = (FILE*)fopen_utf8(path, mode_str)))"""
    assert old in s, "no se encontro el fopen por defecto en vfs_implementation.c"
    p.write_text(s.replace(old, new, 1))
    print("parche dup(fd) aplicado a vfs_implementation.c")
PYEOF

# REUSE_LIBS=1: reutiliza libpcsx/liborange ya compiladas en .build/apk/lib
# REUSE_CORE=1: reutiliza solo libpcsx y recompila el puente Orange
if [ "${REUSE_CORE:-}" = "1" ]; then
  for ABI in $ABIS; do
    [ -f "$WORK/apk/lib/$ABI/libpcsx.so" ] || { echo "REUSE_CORE=1 pero falta libpcsx de $ABI"; exit 1; }
    case "$ABI" in
      arm64-v8a) TRIPLE=aarch64-linux-android24;;
      armeabi-v7a) TRIPLE=armv7a-linux-androideabi24;;
      x86_64) TRIPLE=x86_64-linux-android24;;
      x86) TRIPLE=i686-linux-android24;;
    esac
    "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" \
      --target="$TRIPLE" -O3 -DNDEBUG -fPIC -shared -Wl,-z,max-page-size=16384 \
      -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
      app/src/main/cpp/orange_bridge.c -o "$WORK/apk/lib/$ABI/liborange.so" -ldl -llog
    "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$WORK/apk/lib/$ABI/liborange.so" || true
  done
  echo "Reutilizando libpcsx, puente Orange recompilado"
elif [ "${REUSE_LIBS:-}" = "1" ]; then
  for ABI in $ABIS; do
    [ -f "$WORK/apk/lib/$ABI/libpcsx.so" ] && [ -f "$WORK/apk/lib/$ABI/liborange.so" ] || {
      echo "REUSE_LIBS=1 pero faltan librerías de $ABI en $WORK/apk/lib"; exit 1; }
  done
  echo "Reutilizando libpcsx/liborange existentes (sin recompilar PCSX)"
else
rm -rf "$WORK/apk"; mkdir -p "$WORK/apk/lib"
for ABI in $ABIS; do
  echo "=== PCSX ReARMed $ABI ==="
  (cd "$WORK/pcsx/jni" && "$ANDROID_NDK_HOME/ndk-build" -j"$(nproc)" \
     APP_ABI="$ABI" APP_PLATFORM=android-24 APP_OPTIM=release NDK_PROJECT_PATH=. \
     APP_BUILD_SCRIPT=./Android.mk NDK_APPLICATION_MK=./Application.mk)
  mkdir -p "$WORK/apk/lib/$ABI"
  cp "$WORK/pcsx/jni/libs/$ABI/libretro.so" "$WORK/apk/lib/$ABI/libpcsx.so"
  echo "=== Puente Orange $ABI ==="
  case "$ABI" in
    arm64-v8a) TRIPLE=aarch64-linux-android24;;
    armeabi-v7a) TRIPLE=armv7a-linux-androideabi24;;
    x86_64) TRIPLE=x86_64-linux-android24;;
    x86) TRIPLE=i686-linux-android24;;
  esac
  "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" \
    --target="$TRIPLE" -O3 -DNDEBUG -fPIC -shared -Wl,-z,max-page-size=16384 \
    -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" \
    app/src/main/cpp/orange_bridge.c -o "$WORK/apk/lib/$ABI/liborange.so" -ldl -llog
  for so in "$WORK/apk/lib/$ABI"/*.so; do
    "$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip" --strip-unneeded "$so" || true
  done
done
fi

BT="$ANDROID_HOME/build-tools/35.0.0"; PLATFORM="$ANDROID_HOME/platforms/android-35/android.jar"
rm -rf "$WORK/classes" "$WORK/gen"; mkdir -p "$WORK/classes"
"$BT/aapt2" compile --dir app/src/main/res -o "$WORK/res.zip"
"$BT/aapt2" link -o "$WORK/unsigned.apk" -I "$PLATFORM" \
  --manifest app/src/main/AndroidManifest.xml -A app/src/main/assets "$WORK/res.zip" \
  --java "$WORK/gen" --min-sdk-version 24 --target-sdk-version 35
find app/src/main/java "$WORK/gen" -name '*.java' > "$WORK/sources.txt"
javac -encoding UTF-8 -source 17 -target 17 -cp "$PLATFORM" -d "$WORK/classes" @"$WORK/sources.txt"
"$BT/d8" --lib "$PLATFORM" --min-api 24 --output "$WORK" $(find "$WORK/classes" -name '*.class')

cp "$WORK/unsigned.apk" "$WORK/orange.apk"
(cd "$WORK" && zip -q orange.apk classes.dex && zip -q -r orange.apk apk/lib)
python3 - "$WORK" <<'PY'
import zipfile, shutil, sys, os
os.chdir(sys.argv[1])
src=zipfile.ZipFile('orange.apk'); out=zipfile.ZipFile('orange2.apk','w',zipfile.ZIP_DEFLATED)
for item in src.infolist():
    name=item.filename[4:] if item.filename.startswith('apk/') else item.filename
    comp=zipfile.ZIP_STORED if name=='resources.arsc' else zipfile.ZIP_DEFLATED
    lvl=9 if name.endswith('.so') else 6
    out.writestr(zipfile.ZipInfo(name),src.read(item.filename),compress_type=comp,compresslevel=lvl)
out.close(); src.close(); shutil.move('orange2.apk','orange.apk')
PY
"$BT/zipalign" -f -p 4 "$WORK/orange.apk" "$WORK/orange-aligned.apk"
KEYSTORE="${ORANGE_KEYSTORE:-$HOME/workspace/orange-ps1-signing/orange-ps1.p12}"
if [ -n "${ORANGE_KEYSTORE_PASSWORD:-}" ]; then PASS="$ORANGE_KEYSTORE_PASSWORD"
else PASS="$(cat "$HOME/workspace/orange-ps1-signing/password.txt")"; fi
VERSION="$(grep -o 'android:versionName="[^"]*"' app/src/main/AndroidManifest.xml | cut -d'"' -f2)"
OUT="$ROOT/Orange-PS1-v$VERSION.apk"
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-type PKCS12 --ks-pass "pass:$PASS" \
  --out "$OUT" "$WORK/orange-aligned.apk"
"$BT/apksigner" verify --print-certs "$OUT" | head -3
ls -la "$OUT"; unzip -l "$OUT" | grep -E "lib/.*\.so" || true
echo "OK $OUT"
