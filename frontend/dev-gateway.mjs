import fs from 'node:fs';
import path from 'node:path';

const defaultFile=path.resolve(import.meta.dirname,'../.transport-backend.properties');

export function resolveGateway({target=process.env.DEV_API_TARGET,runtimeFile=process.env.TRANSPORT_RUNTIME_FILE||defaultFile}={}){
  if(target)return new URL(target);
  try{
    const settings=Object.fromEntries(fs.readFileSync(runtimeFile,'utf8').trim().split(/\r?\n/).map(line=>{
      const separator=line.indexOf('=');return [line.slice(0,separator),line.slice(separator+1)];
    }));
    const pid=Number(settings.pid);
    if(!Number.isSafeInteger(pid) || pid<=0)throw Error('Invalid launcher PID');
    process.kill(pid,0); // Ignore discovery left by a stopped launcher.
    const gateway=new URL(settings.gateway);
    if(gateway.protocol!=='http:' || !['127.0.0.1','localhost'].includes(gateway.hostname)
      || gateway.username || gateway.password || gateway.pathname!=='/' || gateway.search || gateway.hash)throw Error('Invalid gateway');
    return gateway;
  }catch{return new URL('http://127.0.0.1:8080');}
}
