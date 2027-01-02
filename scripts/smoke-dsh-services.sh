#!/usr/bin/env bash
# Usage: bash scripts/smoke-dsh-services.sh <trusted installed plugin directory> [release.apk]
# Use a fresh state and print counts only, including when callbacks fail.
set -euo pipefail
plugin=$(cd "${1:?plugin directory}" && pwd -P)
work=$(mktemp -d)
work=$(cd "$work" && pwd -P)
trap 'rm -rf -- "$work"' EXIT
mkdir "$work/state"
if [[ -n ${2:-} ]]; then
  for f in dsh-services dsh-host dsh-bridge; do unzip -p "$2" "assets/$f.mjs" >"$work/$f.mjs"; done
else
  cp "$(dirname "$0")/../app/src/main/assets/"dsh-{services,host,bridge}.mjs "$work/"
fi
cmd=("$(command -v node)")
if [[ -x /system/bin/linker64 ]]; then cmd=(/system/bin/linker64 "${cmd[@]}"); fi
cd "$plugin"
# Optional, explicit self-test for the two read-only verification aliases.
verify=${3:-}
{
cat <<'JSON'
{"id":1,"method":"initialize"}
{"id":2,"method":"tools/list"}
{"id":3,"method":"dsh/stats"}
{"id":4,"method":"dsh/preview"}
{"id":5,"method":"dsh/begin","params":{"input":"hi","model":"demo","step":1}}
{"id":6,"method":"dsh/delta","params":{"text":"hello"}}
{"id":7,"method":"dsh/end","params":{}}
{"id":8,"method":"dsh/stop"}
JSON
if [[ $verify == --verify-aliases ]]; then
cat <<'JSON'
{"id":9,"method":"tools/call","params":{"name":"nv_verify","arguments":{}}}
{"id":10,"method":"tools/call","params":{"name":"gen5_verify","arguments":{}}}
JSON
fi
} | timeout 15 env -i LD_LIBRARY_PATH="${LD_LIBRARY_PATH:-}" HOME="$work/state" TMPDIR="$work/state" DSH_HOME="$work/state" \
  "${cmd[@]}" --permission --preserve-symlinks --preserve-symlinks-main --no-addons --max-old-space-size=256 \
  --allow-fs-read="$plugin/package" --allow-fs-read="$work" --allow-fs-write="$work/state" "$work/dsh-bridge.mjs" \
  2>/dev/null | python3 -c '
import json,sys
rows=[json.loads(l) for l in sys.stdin]
assert [r["id"] for r in rows] == list(range(1,len(rows)+1)) and len(rows) in (8,10)
context=rows[4]["result"]
print("prompt nonblank:",bool(context.get("context","").strip()),"prompt errors:",context.get("promptErrors",0))
for r in rows[8:]:
 t=r["result"]
 known="knowledgeText is not defined" in t["content"][0]["text"]
 print(("nv_verify","gen5_verify")[r["id"]-9],"knowledgeText is not defined" if known else "ERROR" if t.get("isError") else "OK")
for r in rows:
 t=r.get("result",{})
 assert "error" not in r, (r["id"],r["error"]["code"])
 print(r["id"],{k:t[k] for k in ("errors","unsupported","presets","routes","panels","sections","listeners","rendered") if type(t.get(k)) is int})
 if "tools" in t: print("tools",len(t["tools"]))
 assert not t.get("errors") and not t.get("unsupported")
s=rows[2]["result"]
assert all(s[k]>0 for k in ("presets","routes","panels"))
assert rows[3]["result"]["rendered"]>0
assert not any(r["result"].get("isError") for r in rows[8:]), "Plugin self-test failed"
'
