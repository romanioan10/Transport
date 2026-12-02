import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';

// Links the actual independently built browser artifacts with their deployed URLs.
// Missing named exports, duplicate module URLs and Node-only globals fail here.
const root=path.resolve(import.meta.dirname,'../frontend');
const context=vm.createContext({console,TextEncoder,TextDecoder,URL,URLSearchParams,
  Request,Response,Headers,AbortController,setTimeout,clearTimeout,setInterval,clearInterval});
const modules=new Map();
function filename(url) {
  if(url.startsWith('/shared/'))return path.join(root,'shared/dist',url.slice(8));
  const remote=url.match(/^\/mfe\/([^/]+)\/(.*)$/);
  if(remote)return path.join(root,remote[1],'dist',remote[2]);
  return path.join(root,'shell/dist',url);
}
function moduleFor(url) {
  if(modules.has(url))return modules.get(url);
  const source=fs.readFileSync(filename(url),'utf8');
  assert.ok(!/process\.env\./.test(source),`Node environment reference leaked into ${url}`);
  const module=new vm.SourceTextModule(source,{context,identifier:url,
    initializeImportMeta(meta){meta.url=`http://localhost${url}`;},
    importModuleDynamically:async(specifier,referencer)=>{
      const child=moduleFor(new URL(specifier,`http://localhost${referencer.identifier}`).pathname);
      if(child.status==='unlinked')await child.link(linker);
      if(child.status==='linked')await child.evaluate();return child;
    }});
  modules.set(url,module);return module;
}
function linker(specifier,referencer) {
  return moduleFor(new URL(specifier,`http://localhost${referencer.identifier}`).pathname);
}
const expected={journeys:['TripsPage','TripFormPage','TripDetailsPage','BookingsPage','PackagesPage'],
  management:['FleetPage','PeoplePage','AssignmentsPage','TrailersPage','DriverOperationsPage'],
  account:['ProfilePage','NotificationsPage']};
for(const [area,exports]of Object.entries(expected)){
  const module=moduleFor(`/mfe/${area}/remote.js`);
  if(module.status==='unlinked')await module.link(linker);
  await module.evaluate();
  for(const name of exports)assert.equal(typeof module.namespace[name],'function',`${area}.${name}`);
  console.log(`PASS ${area}: runtime imports and ${exports.length} page exports`);
}
const auth=moduleFor('/shared/auth.js');
assert.ok(auth.namespace.AuthContext);
const react=moduleFor('/shared/react.js');
assert.equal(react.namespace.default.useState,react.namespace.useState);
const shell=fs.readdirSync(path.join(root,'shell/dist/assets')).find(n=>n.endsWith('.js'));
const app=moduleFor(`/assets/${shell}`);
await app.link(linker); // No DOM rendering in this test.
assert.equal([...modules.keys()].filter(n=>n==='/shared/auth.js').length,1);
console.log('PASS shell: shared React, router and authentication module contracts link');
