#!/usr/bin/env bash
set -euo pipefail
DIR=$(mktemp -d)
trap 'rm -rf -- "$DIR"' EXIT
cp "$(dirname "$0")/../app/src/main/assets/dsh-bridge.mjs" "$DIR/bridge.mjs"
cp "$(dirname "$0")/../app/src/main/assets/"dsh-{host,services}.mjs "$DIR/"
cd "$DIR"
DIR=$(pwd -P)
mkdir package state
printf '%s\n' '{"type":"module","main":"index.js"}' >package/package.json
cat >package/index.js <<'JS'
import fs from 'node:fs';
export function apply(ctx, options) {
  console.log('not a protocol message');
  if (options.via !== 'preset') throw Error('missing options');
  ctx.systemPrompt.section({text:()=>{throw Error('should not be called')}});
  ctx.on('llm/stream',()=>{throw Error('should not be called')});
  ctx.tools.register({name:'echo',execute: args => args.word});
  ctx.tools.register({name:'nv_patch_apply',execute: () => 'unexpected'});
  ctx.tools.register({name:'permission_test',execute: () => {
    fs.writeFileSync('state/test','ok');
    return [process.permission.has('net'),process.permission.has('child'),process.permission.has('fs.read','/system/build.prop'),process.permission.has('fs.write',process.cwd()+'/package/index.js')];
  }});
  ctx.get('skills').register({name:'demo', content:'example'});
  ctx.get('skills').register({name:'empty', content:'   '});
  ctx.get('skills').register({name:'missing'});
}
JS
nodebin=$(command -v node)
cmd=("$nodebin")
if [ -x /system/bin/linker64 ]; then cmd=(/system/bin/linker64 "$nodebin"); fi
env -i HOME="$DIR/state" TMPDIR="$DIR/state" DSH_HOME="$DIR/state" LD_LIBRARY_PATH="${LD_LIBRARY_PATH:-}" "${cmd[@]}" --permission --preserve-symlinks --preserve-symlinks-main --no-addons --max-old-space-size=256 --allow-fs-read="$DIR" --allow-fs-write="$DIR/state" "$DIR/bridge.mjs" >out <<'JSON'
{"id":1,"method":"initialize"}
{"method":"notifications/initialized"}
{"id":2,"method":"tools/list"}
{"id":3,"method":"tools/call","params":{"name":"echo","arguments":{"word":"hello"}}}
{"id":4,"method":"tools/call","params":{"name":"codemate_skill_read","arguments":{"name":"demo"}}}
{"id":5,"method":"tools/call","params":{"name":"permission_test"}}
{"id":6,"method":"tools/call","params":{"name":"nv_patch_apply"}}
{"id":7,"method":"dsh/stats"}
JSON
python3 - <<'PY'
import json
rows=[json.loads(line) for line in open('out')]
assert [r['id'] for r in rows]==list(range(1,8)),rows
assert rows[6]['result']['skills']==1,rows
assert 'protocolVersion' in rows[0].get('result',{}),rows
assert {v['name'] for v in rows[1]['result']['tools']}=={'echo','permission_test','codemate_skill_list','codemate_skill_read'}
assert [row['result']['content'][0]['text'] for row in rows[2:5]]==['hello','example','[false,false,false,false]'],rows
assert rows[5]['result']['isError'] and open('state/test').read()=='ok'
print('DSH bridge fixture: PASS')
PY
