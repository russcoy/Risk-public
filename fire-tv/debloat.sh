#!/usr/bin/env bash
# Disable Amazon ads, telemetry and bloat on a Fire TV over ADB.
#
# Usage:  ./debloat.sh <tv-ip> [--dry-run] [--hard]
#         ./debloat.sh <tv-ip> --list        # show installed Amazon packages
#
#   --dry-run  show what would change, change nothing
#   --hard     if "pm disable-user" is refused for a package (Fire OS blocks
#              some), remove it for user 0 instead with "pm uninstall -k --user 0".
#              The app stays on the system partition; restore.sh brings it back.
#
# Set ADB=/path/to/adb to override the adb location.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PACKAGES_FILE="${PACKAGES_FILE:-$SCRIPT_DIR/packages.txt}"
ADB="${ADB:-$HOME/Claude/fire-tv/android-tools/platform-tools/adb}"
[[ -x "$ADB" ]] || ADB="$HOME/android-tools/platform-tools/adb"
[[ -x "$ADB" ]] || ADB="$(command -v adb || true)"
[[ -n "$ADB" ]] || { echo "adb not found. Install platform-tools to ~/Claude/fire-tv/android-tools or set ADB=." >&2; exit 1; }

# Packages that must never be disabled, whatever packages.txt says.
PROTECTED=(
  com.amazon.tv.launcher
  com.amazon.tv.settings.v2
  com.amazon.vizzini
  com.amazon.tv.inputpreference.service
  com.amazon.tv.oobe
  com.amazon.tv.ime
  com.amazon.venezia
  com.amazon.device.software.ota
  com.amazon.tv.forcedotaupdater.v2
  com.amazon.tv.easyupgrade
  com.android.systemui
  com.android.settings
)

usage() { sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }

IP="${1:-}"; [[ -n "$IP" && "$IP" != -* ]] || usage; shift
DRY_RUN=0; HARD=0; LIST=0
for arg in "$@"; do
  case "$arg" in
    --dry-run) DRY_RUN=1 ;;
    --hard)    HARD=1 ;;
    --list)    LIST=1 ;;
    *) usage ;;
  esac
done
[[ "$IP" == *:* ]] || IP="$IP:5555"

echo "Connecting to $IP (accept the 'Allow USB debugging' prompt on the TV if it appears)..."
"$ADB" connect "$IP" >/dev/null
for _ in 1 2 3 4 5 6 7 8 9 10; do
  state="$("$ADB" -s "$IP" get-state 2>/dev/null || true)"
  [[ "$state" == "device" ]] && break
  sleep 2
done
[[ "${state:-}" == "device" ]] || { echo "Could not connect to $IP (state: ${state:-none}). Is ADB debugging on, and did you allow this computer on the TV?" >&2; exit 1; }

sh_() { "$ADB" -s "$IP" shell "$@" 2>&1 | tr -d '\r'; }

model="$(sh_ getprop ro.product.model)"; fireos="$(sh_ getprop ro.build.version.name)"
echo "Connected: $model ($fireos)"

if (( LIST )); then
  echo "Installed Amazon packages (disabled ones marked):"
  disabled="$(sh_ pm list packages -d | sed 's/^package://')"
  sh_ pm list packages | sed 's/^package://' | grep -E '^com\.amazon' | sort | while read -r p; do
    if grep -qx "$p" <<<"$disabled"; then echo "  [disabled] $p"; else echo "             $p"; fi
  done
  exit 0
fi

installed="$(sh_ pm list packages -u | sed 's/^package://')"   # includes removed-for-user
present="$(sh_ pm list packages | sed 's/^package://')"        # installed for user 0
disabled="$(sh_ pm list packages -d | sed 's/^package://')"

done_n=0; skip_n=0; fail_n=0
log="$SCRIPT_DIR/debloat-$(date +%Y%m%d-%H%M%S).log"
(( DRY_RUN )) && log=/dev/null

while IFS= read -r line; do
  pkg="${line%%#*}"; pkg="$(echo "$pkg" | xargs)"
  [[ -z "$pkg" ]] && continue
  if printf '%s\n' "${PROTECTED[@]}" | grep -qx "$pkg"; then
    echo "  PROTECTED  $pkg (refusing)"; continue
  fi
  if ! grep -qx "$pkg" <<<"$installed"; then
    echo "  not found  $pkg"; ((skip_n++)) || true; continue
  fi
  if ! grep -qx "$pkg" <<<"$present"; then
    echo "  already    $pkg (removed for user 0)"; ((skip_n++)) || true; continue
  fi
  if grep -qx "$pkg" <<<"$disabled"; then
    echo "  already    $pkg"; ((skip_n++)) || true; continue
  fi
  if (( DRY_RUN )); then echo "  would do   $pkg"; continue; fi

  out="$(sh_ pm disable-user --user 0 "$pkg")"
  if grep -q "disabled-user" <<<"$out"; then
    echo "  disabled   $pkg"; echo "disabled $pkg" >>"$log"; ((done_n++)) || true
  elif (( HARD )); then
    out2="$(sh_ pm uninstall -k --user 0 "$pkg")"
    if grep -q "Success" <<<"$out2"; then
      echo "  removed    $pkg (disable refused; uninstalled for user 0)"; echo "removed $pkg" >>"$log"; ((done_n++)) || true
    else
      echo "  FAILED     $pkg: $out / $out2"; ((fail_n++)) || true
    fi
  else
    echo "  FAILED     $pkg: $out  (try --hard)"; ((fail_n++)) || true
  fi
done < "$PACKAGES_FILE"

echo
echo "Done: $done_n changed, $skip_n skipped, $fail_n failed."
(( DRY_RUN )) || { [[ -s "$log" ]] && echo "Log: $log"; echo "Restart the TV (Settings > Device & Software > Restart) to clear cached ads."; }
