import http from 'node:http';
import https from 'node:https';
import fs from 'node:fs';
import path from 'node:path';
import {resolveGateway} from '../frontend/dev-gateway.mjs';
const root=path.resolve(import.meta.dirname,'../frontend');
const areas=['journeys','management','account'];
const types={'.js':'text/javascript','.css':'text/css','.html':'text/html','.svg':'image/svg+xml','.png':'image/png'};
const stat=file=>{try{return fs.statSync(file);}catch{return null;}};
const server=http.createServer((request,response)=>{
  const pathname=new URL(request.url,'http://localhost').pathname;
  if(pathname.startsWith('/api/')){
    const gateway=resolveGateway();
    const headers={...request.headers,host:gateway.host};
    // Browser requests to this frontend's /api are same-origin. Preserve that
    // boundary when proxying to Spring, whose internal host/port is different.
    // Foreign origins remain intact so the backend still applies its CORS policy.
    if(headers.origin && request.headers.host){
      try{
        const frontend=new URL(`http://${request.headers.host}`);
        if(['localhost','127.0.0.1'].includes(frontend.hostname) && new URL(headers.origin).origin===frontend.origin){
          delete headers.origin;
        }
      }catch{ /* Keep malformed/opaque origins for the backend to reject. */ }
    }
    const upstream=(gateway.protocol==='https:'?https:http).request(new URL(request.url,gateway),{
      method:request.method,headers},remote=>{
        response.writeHead(remote.statusCode,remote.headers);remote.on('error',()=>response.destroy());remote.pipe(response);
      });
    upstream.on('error',()=>{if(!response.headersSent){response.writeHead(503,{'Content-Type':'application/json'});response.end('{"status":503,"message":"Gateway unavailable"}');}else response.destroy();});
    request.on('aborted',()=>upstream.destroy());response.on('close',()=>upstream.destroy());request.pipe(upstream);return;
  }
  let area='shell',suffix=pathname;
  if(pathname.startsWith('/shared/')){area='shared';suffix=pathname.slice(7);}
  for(const candidate of areas)if(pathname.startsWith(`/mfe/${candidate}/`)){area=candidate;suffix=pathname.slice(`/mfe/${candidate}`.length);}
  const directory=path.join(root,area,'dist');
  let file=path.resolve(directory,'.'+suffix);
  if(!file.startsWith(directory+path.sep) && file!==directory){response.writeHead(403);response.end();return;}
  if(area==='shell' && (!stat(file) || stat(file)?.isDirectory()) && !path.extname(pathname))file=path.join(directory,'index.html');
  if(!stat(file)?.isFile()){response.writeHead(404);response.end('Asset not found; build the frontend first.');return;}
  response.writeHead(200,{'Content-Type':types[path.extname(file)]||'application/octet-stream','Cache-Control':'no-cache'});
  const stream=fs.createReadStream(file);stream.on('error',()=>response.destroy());stream.pipe(response);
});
let port=Number(process.env.DEV_PORT||5173);
if(!Number.isInteger(port) || port<1 || port>65535)throw new Error('DEV_PORT must be an integer from 1 to 65535');
server.on('error',error=>{
  if(['EADDRINUSE','EACCES'].includes(error.code) && port<65535){
    console.log(`Port ${port} is unavailable; trying ${port+1}.`);
    server.listen(++port,'127.0.0.1');
  }else{
    console.error(`Frontend could not start: ${error.message}`);
    process.exitCode=1;
  }
});
server.on('listening',()=>{
  console.log(`Distributed frontend: http://127.0.0.1:${server.address().port}; rebuild changed applications, then reload.`);
  console.log(`API proxy: /api -> ${resolveGateway().origin}/api`);
});
server.listen(port,'127.0.0.1');
