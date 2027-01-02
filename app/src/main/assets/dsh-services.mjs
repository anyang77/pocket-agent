// Local services only. No socket, WebView, child plugin loader or model configuration.
import { Readable, Writable } from 'node:stream';
import { finished } from 'node:stream/promises';

function insert(map, id, item) {
  if (typeof id !== 'string' || !id.trim() || id.length > 256 || map.size >= 128 || map.has(id))
    throw new Error('Invalid, duplicate or excess registration');
  map.set(id, item);
  return () => { if (map.get(id) === item) map.delete(id); };
}

// Support simple Node GET handlers in addition to Fetch resources. A plugin can
// only read its own explicit anonymous routes; never supply an authenticated peer.
async function nodeResponse(handler, request, url) {
  const req = Object.assign(Readable.from([]), {method:request.method, url:url.pathname+url.search,
    headers:Object.fromEntries(request.headers), signal:request.signal});
  const headers = new Headers(), chunks = [];
  let size = 0;
  const res = new Writable({write(chunk, _, done) {
    size += chunk.length;
    if (size > 262144) return done(new Error('Local response too large'));
    chunks.push(Buffer.from(chunk)); done();
  }});
  Object.assign(res, {statusCode:200,
    setHeader(name, value) { headers.set(name, value); return res; },
    getHeader(name) { return headers.get(name) ?? undefined; },
    removeHeader(name) { headers.delete(name); },
    writeHead(status, reason, values) {
      res.statusCode = status;
      for (const [k,v] of Object.entries(typeof reason === 'string' ? values || {} : reason || {})) headers.set(k,v);
      return res;
    }
  });
  const done = finished(res, {cleanup:true});
  try {
    await Promise.all([Promise.resolve().then(()=>handler(req,res)),done]);
    const empty = request.method === 'HEAD' || [204,205,304].includes(res.statusCode);
    return new Response(empty ? null : Buffer.concat(chunks), {status:res.statusCode,headers});
  } finally { req.destroy(); res.destroy(); }
}

function localWeb(routes) {
  const origin = 'https://codemate.invalid';
  return {
    host:'codemate.invalid', protocol:'https:', port:undefined, getOrigin:()=>origin,
    register(route) {
      const {kind,path,handler,resource,auth} = route;
      if (!['exact','prefix'].includes(kind) || typeof path !== 'string' || !path.startsWith('/') ||
          (typeof handler !== 'function' && typeof resource !== 'function')) throw new Error('Invalid local route');
      return insert(routes,kind+':'+path,{kind,path,handler,resource,auth});
    },
    async readResource(request) {
      const url = new URL(request.url);
      const denied = status => new Response(null,{status});
      if (url.origin !== origin || url.username || url.password) return denied(403);
      if (!['GET','HEAD'].includes(request.method)) return denied(405);
      const route = routes.get('exact:'+url.pathname) || [...routes.values()]
        .filter(r=>r.kind==='prefix' && (url.pathname===r.path || url.pathname.startsWith(r.path.endsWith('/')?r.path:r.path+'/')))
        .sort((a,b)=>b.path.length-a.path.length)[0];
      if (!route) return denied(404);
      const policy = typeof route.auth === 'function' ? route.auth({url,method:request.method,headers:request.headers,
        signal:request.signal,transport:'http'}) : route.auth;
      if (policy !== 'anonymous') return denied(403);
      const signal = AbortSignal.any([request.signal,AbortSignal.timeout(1500)]);
      signal.throwIfAborted();
      const local = new Request(request,{signal});
      let abort;
      const limit = new Promise((_,reject)=>{ abort=()=>reject(signal.reason); signal.addEventListener('abort',abort,{once:true}); });
      try { return await Promise.race([limit,route.resource ? route.resource(local) : nodeResponse(route.handler,local,url)]); }
      finally { signal.removeEventListener('abort',abort); }
    }
  };
}

const text = value => ['string','number','boolean'].includes(typeof value) ?
  String(value).slice(0,240).replace(/[\u0000-\u001f\u007f\u202a-\u202e\u2066-\u2069]/g,' ').trim() : '';

// Take one declarative view snapshot, not actions, HTML, links or scripts.
async function snapshot(panel) {
  const scope = {}, caps = {locale:'zh-CN'};
  const root = await panel.view(scope,caps);
  let data = {}, close;
  if (typeof panel.data === 'function') {
    try { close = await panel.data(scope, value=>{data=value}); }
    finally { if (typeof close === 'function') await close(); }
  }
  function resolve(v) {
    if (typeof v?.$ !== 'string' || !/^data(?:\.[\w-]+){1,6}$/.test(v.$)) return text(v);
    let val=data;
    for (const k of v.$.split('.').slice(1)) val=val!=null && Object.hasOwn(val,k) ? val[k] : undefined;
    return text(val);
  }
  const lines=[];
  let count=0;
  function visit(node,depth) {
    if (!node || ++count>128 || depth>8 || lines.length>=48) return;
    if (typeof node==='string') { if (text(node)) lines.push(text(node)); return; }
    if (['html','script','webview','button','input','password'].includes(node.type)) return;
    const row=[node.title,node.label,node.text,node.value,node.caption,node.subtitle].map(resolve).filter(Boolean);
    if (row.length) lines.push(row.join(' · ').slice(0,400));
    const children=Array.isArray(node) ? node : node.children ?? node.items;
    if (Array.isArray(children)) for (const child of children.slice(0,64)) visit(child,depth+1);
  }
  visit(root,0);
  return lines.join('\n').slice(0,4096);
}

export function localServices() {
  const presets=new Map(), routes=new Map(), panels=new Map();
  const current={id:'codemate',name:'CodeMate'};
  const agentPresets={
    defaultId:current.id,
    async register(def) {
      if (def.id===current.id || !Array.isArray(def.plugins)) throw new Error('Invalid preset');
      const off=insert(presets,def.id,{id:def.id,name:text(def.name),description:text(def.description),
        ...(def.plugins.length ? {broken:'CodeMate 不加载预设中的子插件'} : {})});
      return async()=>off();
    },
    async list() { return [current,...presets.values()].map(item=>({...item})); },
    async resolve(id=current.id) {
      const item=id===current.id ? current : presets.get(id);
      if (!item) throw new Error('Unknown preset');
      return {...item};
    },
    async remoteExportList() { return {presets:(await agentPresets.list()).map(p=>({...p,isDefault:p.id===current.id}))}; },
    presetForSession:()=>current.id, composedPreset:()=>current.id, remoteComposedPreset:async()=>current.id
  };
  const dshGo={panel(id, spec) {
    if (typeof spec?.view !== 'function') throw new Error('Missing panel view');
    return insert(panels,id,spec);
  }};
  return {
    services:{agentPresets,webServer:localWeb(routes),dshGo},
    stats:()=>({presets:presets.size,routes:routes.size,panels:panels.size}),
    async preview() {
      const lines=[];
      for (const p of [...presets.values()].slice(0,8)) lines.push('预设 · '+(p.name||text(p.id)));
      let rendered=0;
      for (const [id,panel] of [...panels].slice(0,4)) {
        let content='';
        try { content=await snapshot(panel); } catch { /* isolate a failed view */ }
        if (content) rendered++;
        lines.push('面板 · '+text(id)+'\n'+(content||'此面板暂无可预览的文本'));
      }
      return {text:lines.join('\n\n').slice(0,12000),rendered};
    },
    clear() { presets.clear(); routes.clear(); panels.clear(); }
  };
}
