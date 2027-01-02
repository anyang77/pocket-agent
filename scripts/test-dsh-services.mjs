import assert from 'node:assert/strict';
import {createHost} from '../app/src/main/assets/dsh-host.mjs';
const h=createHost({},{}), other=createHost({},{});
const {agentPresets:presets,webServer:web,dshGo:go}=h.ctx;
let injected=false;
h.ctx.inject(['agentPresets','webServer','dshGo'],ctx=>{injected=ctx.get('webServer')===web;});
assert.ok(injected);
const offPreset=await presets.register({id:'extra',name:'Demo',plugins:[]});
assert.equal((await presets.list()).length,2);
assert.deepEqual((await presets.remoteExportList()).presets.map(p=>p.isDefault),[true,false]);
const extra=await presets.resolve('extra');extra.name='changed';
assert.equal((await presets.resolve('extra')).name,'Demo');
await assert.rejects(presets.register({id:'codemate',plugins:[]}));
await assert.rejects(presets.register({id:'extra',plugins:[]}));
assert.equal((await other.ctx.agentPresets.list()).length,1);
let disposed=false;
const offPanel=go.panel('status',{
  view:(_,caps)=>({type:'stack',title:caps.locale,children:[{type:'metric',label:'Count',value:{$:'data.n'}},
    {type:'button',text:'action'},{type:'html',text:'unsafe'}]}),
  data:(_,emit)=>{emit({n:42});return ()=>{disposed=true;}}});
go.panel('bad',{view(){throw Error('unavailable');}});
const preview=await h.preview();
assert.equal(preview.rendered,1);assert.ok(disposed);
assert.match(preview.text,/Demo/);assert.match(preview.text,/zh-CN\nCount · 42/);
assert.doesNotMatch(preview.text,/unsafe|action/);
const read=(path,method='GET')=>web.readResource(new Request(web.getOrigin()+path,{method}));
assert.equal(web.port,undefined);
const offRoute=web.register({kind:'prefix',path:'/local',auth:'anonymous',resource:async()=>new Response('resource')});
web.register({kind:'exact',path:'/local/demo',auth:'anonymous',handler(req,res){
  res.writeHead(201,{'Content-Type':'text/plain'});res.end(req.url);
}});
web.register({kind:'exact',path:'/local/private',auth:'required',handler(){assert.fail()}});
web.register({kind:'exact',path:'/private',handler(){assert.fail()}});
web.register({kind:'exact',path:'/denied',auth:()=> 'deny',handler(){assert.fail()}});
const response=await read('/local/demo?a=b');
assert.equal(response.status,201);assert.equal(await response.text(),'/local/demo?a=b');
assert.equal(await (await read('/local/other')).text(),'resource');
assert.equal((await read('/locality')).status,404);
assert.equal((await read('/local/demo','POST')).status,405);
assert.equal((await read('/local/private')).status,403);
assert.equal((await read('/private')).status,403);
assert.equal((await read('/denied')).status,403);
assert.equal((await web.readResource(new Request('https://example.invalid/local/demo'))).status,403);
assert.equal((await other.ctx.webServer.readResource(new Request(web.getOrigin()+'/local/demo'))).status,404);
assert.equal(h.stats().unsupported,0);assert.equal(h.stats().routes,5);
offRoute();assert.equal((await read('/local/other')).status,404);
offPanel();await offPreset();assert.equal(h.stats().panels,1);assert.equal(h.stats().presets,0);
await h.dispose();assert.equal(h.stats().routes,0);assert.equal(h.stats().panels,0);
console.log('DSH local services: registry, preview, route dispatch, authorization, cleanup, isolation PASS');
