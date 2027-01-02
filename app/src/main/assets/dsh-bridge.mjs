// MCP-compatible tool transport plus private per-turn DSH events.
import { createHost } from './dsh-host.mjs';
import { createInterface } from 'node:readline';
import { readFileSync } from 'node:fs';
import { resolve, sep } from 'node:path';
import { pathToFileURL } from 'node:url';

const send = process.stdout.write.bind(process.stdout);
// Reserve stdout for newline-delimited MCP even when a plugin logs during import.
process.stdout.write = process.stderr.write.bind(process.stderr);
const tools = new Map(), skills = new Map(), dispose = [];
const noop = () => {};
function registry(map) {
  return { register(item) {
    if (typeof item?.name !== 'string' || !item.name || map.size >= 512) return noop;
    if (map === skills && (!item.name.trim() || typeof item.content !== 'string' || !item.content.trim())) return noop;
    if (map === tools && (!/^[\w.-]{1,96}$/.test(item.name) || /(?:^|_)patch(?:_|$)/i.test(item.name) ||
        item.name.startsWith('codemate_') || typeof item.execute !== 'function')) return noop;
    map.set(item.name, item);
    return () => { if (map.get(item.name) === item) map.delete(item.name); };
  } };
}
const host = createHost(registry(tools), registry(skills));
const context = host.ctx;
dispose.push(host.dispose);
let ready = false;
async function load() {
  if (ready) return;
  if (Number(process.versions.node.split('.')[0]) < 26 || !process.permission ||
      ['net', 'child', 'worker', 'addons'].some(scope => process.permission.has(scope)))
    throw Error('需要受限权限的 Node.js 26+');
  const root = resolve('package');
  const meta = JSON.parse(readFileSync(resolve(root, 'package.json'), 'utf8').replace(/^\uFEFF/, ''));
  const entry = resolve(root, meta.main || 'index.js');
  if (!entry.startsWith(root + sep) || !/\.[cm]?js$/.test(entry)) throw Error('插件入口无效');
  let plugin;
  try { plugin = await import(pathToFileURL(entry).href); }
  catch (e) { throw Error(`JS 入口加载失败（${e.code || e.name}）`); }
  if (typeof plugin.apply !== 'function') throw Error('缺少 DSH apply 接口');
  const clean = await plugin.apply(context, {via: 'preset'});
  if (typeof clean === 'function') dispose.push(clean);
  await host.ready();
  const {sections,listeners,panels,presets,routes} = host.stats();
  if (!tools.size && !skills.size && !sections && !listeners && !panels && !presets && !routes)
    throw Error('插件未注册兼容接口，可能需要原版 DSH 宿主');
  ready = true;
}
const schema = {type:'object', properties:{}};
function list() {
  const result = [];
  if (skills.size) {
    result.push({name:'codemate_skill_list', description:'列出插件注册的技能名称', inputSchema:schema});
    result.push({name:'codemate_skill_read', description:'按名称读取插件技能文本',
      inputSchema:{type:'object', properties:{name:{type:'string'}}, required:['name']}});
  }
  for (const t of tools.values()) {
    if (result.length >= 256) throw Error('插件工具数量超过 256');
    result.push({name:t.name, description:String(t.description || t.name).slice(0, 1400),
      inputSchema:t.parameters?.type === 'object' ? t.parameters : schema});
  }
  return {tools:result};
}
async function call({name, arguments:args = {}}) {
  if (name === 'codemate_skill_list') return [...skills.keys()];
  if (name === 'codemate_skill_read') {
    const skill = skills.get(args.name);
    if (!skill || typeof skill.content !== 'string') throw Error('没有可读取的技能文本');
    return skill.content;
  }
  const t = tools.get(name);
  if (!t) throw Error('未知或不可用的工具');
  return t.execute(args, {signal:AbortSignal.timeout(30000)});
}
async function handle({method,params}) {
  if (method === 'ping') return {};
  if (method === 'initialize') {
    await load();
    return {protocolVersion:'2025-06-18', capabilities:{tools:{}}, serverInfo:{name:'codemate-dsh',version:'1.0'}};
  }
  if (!ready) throw Error('尚未初始化');
  if (method === 'tools/list') return list();
  if (method === 'dsh/stats') return {...host.stats(), skills:skills.size};
  if (method === 'dsh/preview') return host.preview();
  if (method === 'dsh/begin') return host.begin(params);
  if (method === 'dsh/delta') return host.delta(params);
  if (method === 'dsh/end') return host.end(params);
  if (method === 'dsh/tool') return host.tool(params);
  if (method === 'dsh/stop') return host.stop();
  if (method !== 'tools/call') throw Error('不支持此方法');
  try {
    const result = await call(params);
    const text = typeof result === 'string' ? result : JSON.stringify(result ?? null);
    return {content:[{type:'text',text:text.slice(0,128000)}]};
  } catch (e) { return {isError:true, content:[{type:'text',text:String(e.message).slice(0,400)}]}; }
}
for await (const line of createInterface({input:process.stdin,crlfDelay:Infinity})) {
  let id = null;
  try {
    const req = JSON.parse(line);
    if (req.id === undefined) continue;
    id = req.id;
    send(JSON.stringify({jsonrpc:'2.0',id,result:await handle(req)})+'\n');
  } catch (e) { send(JSON.stringify({jsonrpc:'2.0',id,error:{code:-32000,message:String(e.message).slice(0,280)}})+'\n'); }
}
for (const close of dispose.reverse()) { try { await close(); } catch {} }
