#!/usr/bin/env bash
# Re-enable everything debloat.sh can disable.
#
# Usage:  ./restore.sh <tv-ip>               # restore every package in packages.txt (active and optional)
#         ./restore.sh <tv-ip> <package>...   # restore only the named packages
#
# Works whether a package was disabled (pm disable-user) or removed for user 0
# (debloat.sh --hard). Set ADB=/path/to/adb to override the adb location.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
PACKAGES_FILE="${PACKAGES_FILE:-$SCRIPT_DIR/packages.txt}"
ADB="${ADB:-$HOME/Claude/fire-tv/android-tools/platform-tools/adb}"
[[ -x "$ADB" ]] || ADB="$HOME/android-tools/platform-tools/adb"
[[ -x "$ADB" ]] || ADB="$(command -v adb || true)"
[[ -n "$ADB" ]] || { echo "adb not found. Install platform-tools to ~/Claude/fire-tv/android-tools or set ADB=." >&2; exit 1; }

IP="${1:-}"; [[ -n "$IP" && "$IP" != -* ]] || { sed -n '2,8p' "$0" | sed 's/^# \{0,1\}//'; exit 1; }
shift
[[ "$IP" == *:* ]] || IP="$IP:5555"

echo "Connecting to $IP..."
"$ADB" connect "$IP" >/dev/null
for _ in 1 2 3 4 5 6 7 8 9 10; do
  state="$("$ADB" -s "$IP" get-state 2>/dev/null || true)"
  [[ "$state" == "device" ]] && break
  sleep 2
done
[[ "${state:-}" == "device" ]] || { echo "Could not connect to $IP." >&2; exit 1; }

sh_() { "$ADB" -s "$IP" shell "$@" 2>&1 | tr -d '\r'; }

if (( $# )); then
  pkgs=("$@")
else
  # Every package named in packages.txt, including "#-" optional lines.
  # (while-read instead of mapfile: macOS ships bash 3.2)
  pkgs=()
  while IFS= read -r p; do pkgs+=("$p"); done < <(sed -E 's/^#-//; s/#.*//' "$PACKAGES_FILE" | tr -s ' \t' '\n' | grep -E '^[A-Za-z0-9_.]+$' || true)
fi

installed="$(sh_ pm list packages -u | sed 's/^package://')"   # includes removed-for-user
present="$(sh_ pm list packages | sed 's/^package://')"        # installed for user 0
disabled="$(sh_ pm list packages -d | sed 's/^package://')"

(( ${#pkgs[@]} )) || { echo "No packages to restore."; exit 0; }
for pkg in "${pkgs[@]}"; do
  if ! grep -qx "$pkg" <<<"$installed"; then echo "  not found  $pkg"; continue; fi
  if ! grep -qx "$pkg" <<<"$present"; then
    out="$(sh_ cmd package install-existing --user 0 "$pkg")"
    if grep -qi "installed" <<<"$out"; then echo "  reinstalled $pkg"; else echo "  FAILED     $pkg: $out"; continue; fi
  fi
  if grep -qx "$pkg" <<<"$disabled" || ! grep -qx "$pkg" <<<"$present"; then
    out="$(sh_ pm enable --user 0 "$pkg")"
    if grep -q "enabled" <<<"$out"; then echo "  enabled    $pkg"; else echo "  FAILED     $pkg: $out"; fi
  else
    echo "  ok         $pkg"
  fi
done

echo
echo "Restart the TV (Settings > Device & Software > Restart) to finish."
