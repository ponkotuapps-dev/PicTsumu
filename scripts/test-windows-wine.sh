#!/usr/bin/env bash
# Optional compatibility smoke test; this does not replace Windows 11 testing.
set -euo pipefail
repo_root=$(cd "$(dirname "$0")/.." && pwd)
: "${PICTSUMU_WINE:?Set PICTSUMU_WINE to a wine64 executable}"
export WINEPREFIX=${WINEPREFIX:-"$repo_root/renderer/target/wine-prefix"}
export WINEARCH=win64 WINEDEBUG=${WINEDEBUG:--all}
export TMPDIR=${PICTSUMU_WINE_TMPDIR:-"$repo_root/renderer/target/wine-runtime"}
export XDG_RUNTIME_DIR="$TMPDIR"
mkdir -p "$TMPDIR"
chmod 700 "$TMPDIR"
cd "$repo_root"
python3 tests/integration/windows_wine.py
shopt -s nullglob
files=(renderer/target/x86_64-pc-windows-gnu/debug/build/pictsumu-renderer-core/*/out/*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/pictsumu_renderer_core-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/pixel_store-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/tile_image-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/draw-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/table-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/table_snapshot-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/orientation-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/size_limit-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/layout-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/scene-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/render-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/render_recovery-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/inspect-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/input_handle-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/import-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/stack-*.exe)
((${#files[@]} >= 8)) || { echo 'Windows tests not built; run cargo run --manifest-path renderer/Cargo.toml -p xtask -- build windows' >&2; exit 1; }
for test_exe in "${files[@]}"; do "$PICTSUMU_WINE" "$test_exe"; done
if [[ ${1:-} == --large ]]; then
  for test_exe in renderer/target/x86_64-pc-windows-gnu/debug/build/pictsumu-renderer-core/*/out/pixel_store-*.exe renderer/target/x86_64-pc-windows-gnu/debug/deps/pixel_store-*.exe; do "$PICTSUMU_WINE" "$test_exe" --ignored; done
fi
