import assert from 'node:assert/strict';
import fs from 'node:fs';
import vm from 'node:vm';
import ts from '../frontend/node_modules/typescript/lib/typescript.js';

const source=fs.readFileSync(new URL('../frontend/shell/src/components/NotificationBridge.tsx',import.meta.url),'utf8');
const code=ts.transpileModule(source,{compilerOptions:{module:ts.ModuleKind.ESNext,jsx:ts.JsxEmit.ReactJSX}}).outputText;

async function check({changeToken=false,unmount=false,expected}){
  let token='old-token',complete,cleanup,expired=0,cancelled=0;
  const context=vm.createContext({AbortController,Event,TextDecoder,setTimeout,clearTimeout,
    localStorage:{getItem:()=>token},sessionStorage:{getItem:()=>null,setItem(){}},
    window:{dispatchEvent:()=>{expired++;}},
    fetch:()=>new Promise(resolve=>{complete=resolve;})});
  const stub=exports=>new vm.SyntheticModule(Object.keys(exports),function(){
    for(const [name,value] of Object.entries(exports))this.setExport(name,value);
  },{context});
  const modules={
    react:stub({useEffect:effect=>{cleanup=effect();}}),
    '../context/auth':stub({useAuth:()=>({user:{id:11}})}),
    '../context/toast':stub({useToast:()=>()=>{}}),
  };
  const bridge=new vm.SourceTextModule(code,{context});
  await bridge.link(name=>{if(!modules[name])throw Error(`Unexpected import ${name}`);return modules[name];});
  await bridge.evaluate();bridge.namespace.default();
  if(changeToken)token='new-token';
  if(unmount)cleanup();
  complete({status:401,body:{cancel:()=>{cancelled++;}}});
  await new Promise(resolve=>setImmediate(resolve));
  assert.equal(expired,expected);
  assert.equal(cancelled,changeToken||unmount?1:0);
  cleanup();
}
await check({changeToken:true,expected:0});
await check({unmount:true,expected:0});
await check({expected:1});
console.log('PASS: stale/aborted notification 401 cannot sign out a new session; current-token 401 still expires authentication');
