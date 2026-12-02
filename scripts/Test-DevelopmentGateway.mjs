import assert from 'node:assert/strict';
import {mkdtempSync,writeFileSync,rmSync,rmdirSync} from 'node:fs';
import {tmpdir} from 'node:os';
import path from 'node:path';
import {resolveGateway} from '../frontend/dev-gateway.mjs';

const directory=mkdtempSync(path.join(tmpdir(),'transport-gateway-'));
const runtimeFile=path.join(directory,'backend.properties');
const resolve=target=>resolveGateway({target:target||'',runtimeFile}).origin;
try{
  assert.equal(resolve(),'http://127.0.0.1:8080');
  writeFileSync(runtimeFile,`pid=${process.pid}\ngateway=http://127.0.0.1:8084\n`);
  assert.equal(resolve(),'http://127.0.0.1:8084');
  assert.equal(resolve('http://127.0.0.1:8099'),'http://127.0.0.1:8099');
  writeFileSync(runtimeFile,`pid=${process.pid}\ngateway=http://127.0.0.1:8085\n`);
  assert.equal(resolve(),'http://127.0.0.1:8085','Discover backend restarts without restarting frontend');
  writeFileSync(runtimeFile,'pid=2147483647\ngateway=http://127.0.0.1:8084\n');
  assert.equal(resolve(),'http://127.0.0.1:8080','Ignore a stopped launcher');
  writeFileSync(runtimeFile,`pid=${process.pid}\ngateway=https://unrelated.example\n`);
  assert.equal(resolve(),'http://127.0.0.1:8080','Discovery only accepts loopback HTTP targets');
  writeFileSync(runtimeFile,'incomplete');
  assert.equal(resolve(),'http://127.0.0.1:8080');
  console.log('PASS: gateway discovery, restart, explicit override, stale process and invalid metadata');
}finally{rmSync(runtimeFile,{force:true});rmdirSync(directory);}
