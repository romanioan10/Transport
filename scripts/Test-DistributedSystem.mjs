import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
const base=(process.env.TEST_BASE_URL||'http://localhost:5173').replace(/\/$/,'');
const run=randomUUID().slice(0,8);
if(!process.env.TEST_ADMIN_EMAIL || !process.env.TEST_ADMIN_PASSWORD)
  throw new Error('Set TEST_ADMIN_EMAIL and TEST_ADMIN_PASSWORD. This test creates disposable business records.');
const password=randomUUID()+'Aa!';
async function request(path,{token,method='GET',body,expected=200}={}) {
  const response=await fetch(base+'/api'+path,{method,headers:{'Content-Type':'application/json',...(token?{Authorization:`Bearer ${token}`}:{})},
    body:body?JSON.stringify(body):undefined,signal:AbortSignal.timeout(15000)});
  const text=await response.text();
  assert.equal(response.status,expected,`${method} ${path}: expected ${expected}, received ${response.status}`);
  return text?JSON.parse(text):null;
}
const admin=(await request('/auth/login',{method:'POST',body:{email:process.env.TEST_ADMIN_EMAIL,password:process.env.TEST_ADMIN_PASSWORD}})).token;
await request('/users/me',{expected:401});
const client=(await request('/auth/register',{method:'POST',body:{email:`client-${run}@example.com`,password,firstName:'Smoke',lastName:'Client'}})).token;
const stranger=(await request('/auth/register',{method:'POST',body:{email:`other-${run}@example.com`,password,firstName:'Other',lastName:'Client'}})).token;
await request('/users',{token:client,expected:403});
const driver=await request('/users',{token:admin,method:'POST',body:{email:`driver-${run}@example.com`,password,firstName:'Smoke',lastName:'Driver',role:'DRIVER',status:'ACTIVE'}});
const vehicle=await request('/vehicles',{token:admin,method:'POST',body:{licensePlate:`TEST-${run}`,model:'Smoke van',passengerCapacity:4,capacityVolume:1000000,capacityWeight:500}});
const origin={country:'Romania',city:'Cluj',addressLine:'Test pickup'};
const destination={country:'Italy',city:'Milan',addressLine:'Test delivery'};
const details=await request('/trips',{token:admin,method:'POST',body:{driverId:driver.id,vehicleId:vehicle.id,
  departureDateTime:new Date(Date.now()+7*86400000).toISOString(),estimatedArrivalDateTime:new Date(Date.now()+8*86400000).toISOString(),
  stops:[{stopOrder:0,type:'ORIGIN',location:origin},{stopOrder:1,type:'DESTINATION',location:destination}]}});
const trip=details.trip;
const driverToken=(await request('/auth/login',{method:'POST',body:{email:`driver-${run}@example.com`,password}})).token;
await request(`/trips/${trip.id}`,{token:driverToken});
await request(`/trips/${trip.id}/manifest`,{token:client,method:'POST',expected:403});
await request(`/trips/${trip.id}/status`,{token:admin,method:'PUT',body:{status:'PLANNED'}});
const bookingInput={tripId:trip.id,pickupStopId:trip.stops[0].id,dropOffStopId:trip.stops[1].id,seatCount:2};
const booking=await request('/bookings',{token:client,method:'POST',body:bookingInput});
await request(`/bookings/${booking.id}`,{token:stranger,expected:403});
await request('/bookings',{token:client,method:'POST',body:{...bookingInput,seatCount:3},expected:409});
const parcel=await request('/package-requests',{token:client,method:'POST',body:{tripId:trip.id,pickup:origin,delivery:destination,
  items:[{lengthCm:10,widthCm:20,heightCm:30,weightKg:2,quantity:1}]}});
await request(`/package-requests/${parcel.id}/status`,{token:admin,method:'PUT',body:{status:'APPROVED'}});
const job=await request(`/trips/${trip.id}/manifest`,{token:admin,method:'POST',expected:202});
let report;
for(let attempt=0;attempt<45;attempt++){
  report=await request(`/reports/${job.id}`,{token:admin});
  if(report.status==='COMPLETED')break;
  assert.notEqual(report.status,'FAILED','RabbitMQ/FaaS job failed');
  await new Promise(r=>setTimeout(r,1000));
}
assert.equal(report.status,'COMPLETED');assert.equal(report.result.passengerSeats,2);assert.equal(report.result.cargoWeightKg,2);
await request(`/trips/${trip.id}/status`,{token:admin,method:'PUT',body:{status:'CANCELLED'}});
let notice;
for(let attempt=0;attempt<30;attempt++){
  const inbox=await request('/notifications',{token:client});
  notice=inbox.find(n=>n.relatedEntityId===trip.id && n.type==='TRIP_CANCELLED');
  if(notice)break;
  await new Promise(r=>setTimeout(r,1000));
}
assert.ok(notice,'Kafka notification must reach durable inbox');
await request(`/notifications/${notice.id}/read`,{token:stranger,method:'PUT',expected:404});
await request(`/notifications/${notice.id}/read`,{token:client,method:'PUT'});
const streamAbort=new AbortController();
const stream=await fetch(base+'/api/notifications/stream',{headers:{Authorization:`Bearer ${client}`,'Last-Event-ID':'0'},signal:streamAbort.signal});
assert.equal(stream.status,200);assert.match(stream.headers.get('content-type'),/text\/event-stream/);
const reader=stream.body.getReader();let data='';const timeout=setTimeout(()=>streamAbort.abort(),10000);
try{while(!data.includes('TRIP_CANCELLED')){const chunk=await reader.read();if(chunk.done)break;data+=new TextDecoder().decode(chunk.value);}}
finally{clearTimeout(timeout);streamAbort.abort();}
assert.match(data,/TRIP_CANCELLED/);
const instances=new Set();
for(let i=0;i<10;i++){
  const response=await fetch(base+'/api/trips/available');assert.equal(response.status,200);
  instances.add(response.headers.get('x-gateway-instance'));
}
assert.deepEqual([...instances].sort(),['gateway-a','gateway-b']);
for(const area of ['journeys','management','account']){
  const response=await fetch(`${base}/mfe/${area}/remote.js`);assert.equal(response.status,200);
  assert.match(await response.text(),/\/shared\/react.js/);
}
console.log('PASS: roles, capacity, ownership, packages, RabbitMQ/FaaS, Kafka inbox, authenticated SSE, remotes and two gateways');
console.log(`Test records retained for inspection; run label ${run}.`);
