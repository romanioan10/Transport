import { test } from 'node:test';
import assert from 'node:assert/strict';
import { summarize } from './handler.mjs';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
const snapshot = () => ({jobId:'job-1',trip:{trip:{id:'trip-1',remainingSeats:4}},
  bookings:[{status:'CONFIRMED',seatCount:3},{status:'CANCELLED',seatCount:8}],
  packages:[{status:'APPROVED',totalVolumeCm3:'4000',totalWeightKg:'7.5'},
    {status:'PENDING',totalVolumeCm3:9000,totalWeightKg:10}]});
test('counts only confirmed seats and approved cargo', () => {
  const result=summarize(snapshot());
  assert.equal(result.passengerSeats,3);assert.equal(result.cargoVolumeCm3,4000);
  assert.equal(result.cargoWeightKg,7.5);assert.equal(result.approvedPackages,1);
});
test('rejects malformed input',()=>assert.throws(()=>summarize({}),/Expected/));
test('rejects invalid numeric business data',()=>{
  const data=snapshot();data.bookings[0].seatCount=-1;
  assert.throws(()=>summarize(data),/numeric/);
});
test('handler executable accepts authenticated JSON stdin and returns JSON stdout',()=>{
  const token='test-only-service-credential-at-least-32-characters';
  const child=spawnSync(process.execPath,[fileURLToPath(new URL('./handler.mjs',import.meta.url))],{
    input:JSON.stringify(snapshot()),encoding:'utf8',env:{...process.env,SERVICE_TOKEN:token,Http_X_Service_Token:token}});
  assert.equal(child.status,0,child.stderr);
  assert.equal(JSON.parse(child.stdout).passengerSeats,3);
});
test('handler executable rejects an invalid invocation credential',()=>{
  const child=spawnSync(process.execPath,[fileURLToPath(new URL('./handler.mjs',import.meta.url))],{
    input:JSON.stringify(snapshot()),encoding:'utf8',env:{...process.env,SERVICE_TOKEN:'test-only-service-credential-at-least-32-characters',Http_X_Service_Token:'wrong'}});
  assert.equal(child.status,1);
  assert.match(JSON.parse(child.stdout).error,/credential/);
});
