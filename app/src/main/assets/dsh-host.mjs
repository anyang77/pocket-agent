// In-process DSH API facade inside the restricted Node child. The Android host
// owns the model request, permission checks, tool results and displayed output.
import { localServices } from './dsh-services.mjs';

export function createHost(tools, skills) {
  const local = localServices();
  const sections = new Set(), handlers = new Map(), disposers = [];
  const supported = new Set(['ready','dispose','agent/created','agent/disposed','agent/pre-step',
    'agent/request','agent/assistant-stream','agent/turn-stopping','llm/stream','system-prompt/assemble',
    'tools/post-execute','tools/result','session/created','session/disposed']);
  const missingEvents = new Set(), missingServices = new Set();
  function recordMissing(group, key) {
    if (missingEvents.size + missingServices.size < 128) group.add(key);
  }
  function labels(group) {
    return [...group].filter(key => typeof key === 'string' && /^[a-zA-Z][\w./:-]{0,63}$/.test(key)).sort().slice(0, 8);
  }
  let agent, active, errors = 0;
  const noop = () => {};
  const services = new Map([...Object.entries(local.services), ['tools', tools], ['skills', skills], ['systemPrompt', {section(item) {
    if (!item || sections.size >= 64 || !['string','function'].includes(typeof item.text)) return noop;
    sections.add(item); return () => sections.delete(item);
  }}]]);
  function on(name, fn, prepend = false) {
    if (!supported.has(name)) { recordMissing(missingEvents, name); return noop; }
    if (typeof fn !== 'function') return noop;
    if (!handlers.has(name)) handlers.set(name, []);
    const list = handlers.get(name);
    if (list.length >= 64) return noop;
    if (prepend) list.unshift(fn); else list.push(fn);
    return () => { const i = list.indexOf(fn); if (i >= 0) list.splice(i, 1); };
  }
  const ctx = {
    ...Object.fromEntries(services), on,
    once(name, fn) { const off = on(name, (...args) => { off(); return fn.apply(ctx, args); }); return off; },
    get(key) { return services.get(key); },
    inject(keys, fn) {
      const required = Array.isArray(keys) ? keys : Object.keys(keys || {}).filter(k => keys[k]);
      const absent = required.filter(k => !services.has(k));
      if (absent.length) { for (const k of absent) recordMissing(missingServices, k); return noop; }
      return fn(ctx);
    },
    effect(fn) { const close = fn(); if (typeof close === 'function') disposers.push(close); return close; }
  };
  async function emit(name, ...args) {
    for (const fn of [...(handlers.get(name) || [])]) {
      try { await fn.apply(ctx, args); } catch { errors++; }
    }
  }
  function chain(name, args, end) {
    return (handlers.get(name) || []).reduceRight((next, fn) => () => fn.call(ctx, ...args, next), end)();
  }
  function stats() {
    return {...local.stats(), sections:sections.size, listeners:[...handlers.values()].reduce((n,x)=>n+x.length,0),
      missingEvents:missingEvents.size, missingEventsNames:labels(missingEvents),
      missingServices:missingServices.size, missingServicesNames:labels(missingServices),
      unsupported:missingEvents.size + missingServices.size, errors};
  }
  async function prompt(context) {
    const assembly = {sections:[], contexts:[], variables:{}};
    for (const item of [...sections].sort((a,b)=>(a.order||0)-(b.order||0))) {
      try {
        const text = typeof item.text === 'function' ? await item.text(context) : item.text;
        if (typeof text === 'string' && text.trim()) assembly.sections.push({name:String(item.name||'plugin'),text:text.slice(0,8192)});
      } catch { errors++; }
    }
    try {
      const rendered = await chain('system-prompt/assemble',[assembly,context],async()=>assembly);
      return (rendered || assembly).sections.slice(0,64).map(s=>String(s.text||'').slice(0,8192)).join('\n').slice(0,8192);
    } catch { errors++; return ''; }
  }
  // A single-use async iterable carries a copy of visible text only. Observers
  // cannot substitute their output for the provider's response.
  function stream(options) {
    const queue = [];
    let done = false, wake, taken = false;
    const source = async function* () {
      if (taken) return;
      taken = true;
      while (true) {
        if (queue.length) yield queue.shift();
        else if (done) return;
        else await new Promise(resolve => { wake = resolve; });
      }
    };
    const task = (async()=>{
      try { for await (const _ of await chain('llm/stream',[options],source)) { /* observe only */ } }
      catch { errors++; }
    })();
    return {
      push(chunk) { if (queue.length < 512) queue.push(chunk); else errors++; wake?.(); },
      async close() { done = true; wake?.(); await task; }
    };
  }
  async function frame(data) {
    await emit('agent/assistant-stream',{agent, frame:{attemptId:active.id,revision:active.step,...data}});
  }
  async function chunk(value) {
    active.pipe.push(structuredClone(value));
    await frame({type:'chunk',index:active.index++,time:Date.now(),chunk:value});
  }
  async function begin({model, input, step}) {
    if (active) await end({aborted:true});
    const signal = AbortSignal.timeout(600000);
    if (!agent) {
      agent = {session:{id:crypto.randomUUID()},modelSelection:{provider:'codemate',model}};
      await emit('session/created',{session:agent.session});
      await emit('agent/created',{agent,source:'new',signal});
    }
    const payload = {agent,turn:1,step,signal};
    await emit('agent/pre-step', payload, async()=>{});
    const context = {agent,session:agent.session,modelSelection:agent.modelSelection,signal};
    const beforePrompt = errors;
    const system = await prompt(context);
    const promptErrors = errors - beforePrompt;
    const options = {provider:'codemate',model,signal,system,sessionId:agent.session.id,purpose:'agent',
      messages:[{role:'user',content:[{type:'text',text:input}]}]};
    try { await chain('agent/request',[payload],async()=>options); } catch { errors++; }
    active = {id:crypto.randomUUID(), step, pipe:stream(options), text:'',index:0};
    await frame({type:'start',turn:1,step});
    return {context:system,promptErrors,...stats()};
  }
  async function delta({text}) {
    if (!active || !text) return {};
    const part = text.slice(0,65536-active.text.length);
    if (part) {
      if (!active.text) await chunk({type:'block-start',index:0,blockType:'text'});
      active.text += part;
      await chunk({type:'text-delta',index:0,text:part});
    }
    return {};
  }
  async function end({aborted=false,tools=false}) {
    if (!active) return stats();
    if (active.text) await chunk({type:'block-end',index:0,block:{type:'text',text:active.text}});
    await chunk({type:'finish',reason:{type:aborted?'aborted':tools?'tool-use':'stop'}});
    await active.pipe.close();
    await frame({type:'end',index:active.index,outcome:aborted?{kind:'abandoned'}:{kind:'committed',eventType:'assistant/message',seq:active.step}});
    active = undefined;
    return stats();
  }
  async function tool({name, success}) {
    if (!agent) return stats();
    const callId = crypto.randomUUID();
    const exec = {agent,name,callId,rootCallId:callId,arguments:{},signal:AbortSignal.timeout(2000)};
    const result = {isError:!success,content:[],...(success?{value:null}:{error:{message:'Tool failed'}})};
    try { await chain('tools/post-execute',[exec,structuredClone(result)],async()=>({kind:'accept'})); }
    catch { errors++; }
    await emit('tools/result',exec,result);
    return stats();
  }
  async function stop() {
    await end({aborted:true});
    if (agent) {
      await emit('agent/turn-stopping',{agent,turn:1,signal:AbortSignal.timeout(1000)});
      await emit('agent/disposed',{agent});
      await emit('session/disposed',{session:agent.session}); agent = undefined;
    }
    return stats();
  }
  async function dispose() {
    await stop(); await emit('dispose');
    for (const fn of disposers.reverse()) { try { await fn(); } catch { errors++; } }
    local.clear();
  }
  return {ctx, ready:()=>emit('ready'), stats, preview:local.preview, begin, delta, end, tool, stop, dispose};
}
