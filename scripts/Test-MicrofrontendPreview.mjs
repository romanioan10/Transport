import assert from 'node:assert/strict';
import {spawn} from 'node:child_process';
import http from 'node:http';
import {once} from 'node:events';
import {mkdtempSync,writeFileSync,rmSync,rmdirSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';

// Model the backend's existing, narrow CORS policy. Mutations from a fallback
// frontend used to arrive with its Origin header and fail here with HTTP 403.
const gateway=http.createServer(async(req,res)=>{
  if(req.headers.origin && req.headers.origin!=='http://localhost:5173'){
    res.writeHead(403);res.end('Invalid CORS request');return;
  }
  if(req.url==='/api/notifications/stream'){
    res.writeHead(200,{'Content-Type':'text/event-stream'});
    res.end('data: {"connected":true}\n\n');return;
  }
  let body='';for await(const chunk of req)body+=chunk;
  res.writeHead(200,{'Content-Type':'application/json'});
  res.end(JSON.stringify({authorization:req.headers.authorization,origin:req.headers.origin,method:req.method,body}));
});
await new Promise((resolve,reject)=>{gateway.once('error',reject);gateway.listen(0,'127.0.0.1',resolve);});
const target=`http://127.0.0.1:${gateway.address().port}`;
const runtimeDirectory=mkdtempSync(path.join(tmpdir(),'transport-preview-'));
const runtimeFile=path.join(runtimeDirectory,'backend.properties');
writeFileSync(runtimeFile,`pid=${process.pid}\ngateway=${target}\n`);
const blockers=[];
async function occupy(port){
  const server=http.createServer();
  try{
    await new Promise((resolve,reject)=>{server.once('error',reject);server.listen(port,'127.0.0.1',resolve);});
    blockers.push(server);
  }catch(error){
    if(!['EADDRINUSE','EACCES'].includes(error.code))throw error;
    // An existing application already makes this port unavailable. Leave it alone.
  }
}
async function verifyFrontend(minimumPort,discover=false){
  const child=spawn(process.execPath,['scripts/Serve-Microfrontends.mjs'],{
    env:{...process.env,DEV_PORT:'5173',DEV_API_TARGET:discover?'':target,TRANSPORT_RUNTIME_FILE:runtimeFile},stdio:['ignore','pipe','pipe']});
  const exited=once(child,'exit');
  let timer,stderr='';child.stderr.on('data',data=>{stderr+=data;});
  try{
    const port=await Promise.race([
      new Promise(resolve=>{
        let output='';child.stdout.on('data',data=>{
          output+=data;const match=output.match(/Distributed frontend: http:\/\/127\.0\.0\.1:(\d+)/);
          if(match)resolve(Number(match[1]));
        });
      }),
      exited.then(([code])=>{throw Error(`Preview exited ${code}: ${stderr}`);}),
      new Promise((_,reject)=>{timer=setTimeout(()=>reject(Error('Preview startup timed out')),10000);})
    ]);
    assert.ok(port>=minimumPort,'Frontend must skip occupied ports');
    const base=`http://127.0.0.1:${port}`;
    for(const url of ['/','/trips','/shared/react.js','/mfe/journeys/remote.js','/mfe/management/remote.js','/mfe/account/remote.js']){
      const response=await fetch(base+url);assert.equal(response.status,200,url);
      assert.match(response.headers.get('content-type'),url.endsWith('.js')?/javascript/:/html/);
    }
    const bearer='Bearer test-only-token';
    const result=await fetch(base+'/api/probe',{headers:{Authorization:bearer}});
    assert.equal((await result.json()).authorization,bearer);
    for(const method of ['POST','PUT','DELETE']){
      const payload=JSON.stringify({fromPort:port});
      const mutation=await fetch(base+'/api/probe',{method,
        headers:{Origin:base,Authorization:bearer,'Content-Type':'application/json'},body:payload});
      assert.equal(mutation.status,200,`${method} on fallback frontend port ${port}`);
      const forwarded=await mutation.json();
      assert.equal(forwarded.method,method);assert.equal(forwarded.authorization,bearer);
      assert.equal(forwarded.body,payload);assert.equal(forwarded.origin,undefined);
    }
    // Browsers can also open the loopback server as localhost rather than 127.0.0.1.
    const localhost=await new Promise((resolve,reject)=>{
      const request=http.request(base+'/api/probe',{method:'POST',headers:{Host:`localhost:${port}`,Origin:`http://localhost:${port}`}},response=>{
        response.resume();response.on('end',()=>resolve(response.statusCode));
      });
      request.on('error',reject);request.end();
    });
    assert.equal(localhost,200,'localhost origin must work too');
    const sse=await fetch(base+'/api/notifications/stream',{headers:{Origin:base,Authorization:bearer}});
    assert.equal(sse.status,200);assert.match(sse.headers.get('content-type'),/text\/event-stream/);
    assert.match(await sse.text(),/"connected":true/);
    const foreign=await fetch(base+'/api/probe',{method:'POST',headers:{Origin:'https://unrelated.example'},body:'{}'});
    assert.equal(foreign.status,403,'Unrelated browser origins still pass through backend CORS');
    console.log(`PASS port ${port}: frontend assets, authenticated GET/POST/PUT/DELETE, request bodies, localhost origin, SSE and cross-origin rejection via ${discover?'discovered':'explicit'} gateway ${target}`);
    return port;
  }finally{
    clearTimeout(timer);child.kill();await exited;
  }
}
try{
  await occupy(5173);const firstPort=await verifyFrontend(5174);
  await occupy(5174);await occupy(firstPort);await verifyFrontend(Math.max(5175,firstPort+1),true);
}finally{
  gateway.closeAllConnections();
  await new Promise(resolve=>gateway.close(resolve));
  await Promise.all(blockers.map(server=>new Promise(resolve=>{
    server.close(resolve);
    server.closeAllConnections();
  })));
  rmSync(runtimeFile,{force:true});rmdirSync(runtimeDirectory);
}
