#!/bin/bash
# "Engine cutoff" matrix: every engine/mode on figure images that are easy to clip (T-poses, arms-out robots).
# Output (dir cutoff/): debug/<label>/ dumps (final_render, subject_mask, source, crop.txt ...), <label>_end.png, meta.tsv, run_log.txt.
# Analysed afterwards by cutoff_check.py. Budget guard: stops launching new runs after BUDGET_MIN minutes.
set +e
set -x
OUT=cutoff; mkdir -p $OUT/debug
PKG=com.smitnk.sketcher
BUDGET_MIN=${BUDGET_MIN:-85}
T0=$(date +%s)
APP_APK=$(find apk -name '*.apk' ! -name '*androidTest*' | head -n 1)
adb install -r "$APP_APK" > $OUT/install.txt 2>&1
adb shell am start -n $PKG/.MainActivity; sleep 6   # warm start, first launch
: > $OUT/run_log.txt
printf 'label\timg\tengine\tmodel\tmode\tfill\tbackground\tgen_seen\twaited_s\n' > $OUT/meta.tsv

# cut_run <label> <img> <engine> <model|-> <mode> <fill|-> <background> [extra am args...]
cut_run() {
  local label=$1 img=$2 eng=$3 model=$4 mode=$5 fill=$6 bgd=$7
  shift 7
  if [ $(( ($(date +%s) - T0) / 60 )) -ge $BUDGET_MIN ]; then
    echo "SKIPPED (budget) $label" >> $OUT/run_log.txt; return
  fi
  local extra=()
  [ "$model" != "-" ] && extra+=(--es model "$model")
  [ "$mode" != "-" ] && extra+=(--es mode "$mode")
  [ "$fill" != "-" ] && extra+=(--es fill "$fill")
  [ "$bgd" = "true" ] && extra+=(--ez background true)
  adb shell am force-stop $PKG
  adb logcat -c
  adb shell am start -n $PKG/.MainActivity --ez autodemo true --es testimage "$img" --es label "$label" \
    --es engine "$eng" --es outline pencil "${extra[@]}" "$@"
  local waited=0 seen=0
  while [ $waited -lt 150 ]; do
    if adb logcat -d -s SketcherGen 2>/dev/null | grep -q "GEN_DONE"; then seen=1; break; fi
    sleep 1; waited=$((waited + 1))
  done
  if [ $seen -eq 1 ]; then
    sleep 4   # lets DebugDump finish writing after GEN_DONE
    adb exec-out screencap -p > $OUT/${label}_end.png
  else
    adb exec-out screencap -p > $OUT/${label}_nogen.png
  fi
  { echo "== $label seen=$seen waited=${waited}s"; adb logcat -d -s SketcherGen | tail -n 12; } >> $OUT/run_log.txt 2>&1
  adb pull /sdcard/Android/data/$PKG/files/debug/$label $OUT/debug/ >/dev/null 2>&1
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$label" "$img" "$eng" "$model" "$mode" "$fill" "$bgd" "$seen" "$waited" >> $OUT/meta.tsv
}

# 7 images x 6 engines = 42 runs (new, most clip-prone images first so the budget guard drops the least valuable)
for img in tpose2 robot elf2 tpose elf cartoon person1; do
  for eng in auto ai cartoon classic fast flow; do
    model=-; [ "$eng" = ai ] && model=informative
    cut_run "${img}_${eng}" "$img" "$eng" "$model" - - false
  done
done
# modes on the three 3D figures = 12 runs (engine ai/informative)
for img in tpose2 robot elf2; do
  cut_run "${img}_m_shading" "$img" ai informative shading - false
  cut_run "${img}_m_color"   "$img" ai informative color   - false
  cut_run "${img}_m_cel"     "$img" ai informative color   cel false
  cut_run "${img}_m_bg"      "$img" ai informative -       - true
done
adb logcat -d -b crash > $OUT/crash.txt 2>&1
echo "total $(( ($(date +%s) - T0) / 60 )) min" >> $OUT/run_log.txt
exit 0
