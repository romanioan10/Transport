import assert from 'node:assert/strict';
import { createRequire } from 'node:module';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
const frontendRoot = path.resolve(import.meta.dirname, '../frontend');
const require = createRequire(path.join(frontendRoot, 'package.json'));
const { createServer } = await import(pathToFileURL(require.resolve('vite')).href);
const server = await createServer({
  configFile: false,
  root: frontendRoot,
  server: { middlewareMode: true, hmr: false },
  optimizeDeps: { noDiscovery: true, include: [] },
  ssr: { external: ['react', 'react-dom', 'react-router-dom'] },
  plugins: [{
    name: 'isolated-dashboard-render-fixtures', enforce: 'pre',
    resolveId(source) {
      if (source.endsWith('/context/auth')) return '\0fixture-auth';
      if (source.endsWith('/hooks/useResource')) return '\0fixture-resource';
      if (source.endsWith('/hooks/useNow')) return '\0fixture-now';
    },
    load(id) {
      if (id === '\0fixture-auth') return 'export function useAuth(){return globalThis.__uiFixture.auth}';
      if (id === '\0fixture-resource') return 'export function useResource(){return {data:globalThis.__uiFixture.data,loading:false,error:"",refresh(){}}}';
      if (id === '\0fixture-now') return 'export function useNow(){return globalThis.__uiFixture.now}';
    },
  }],
});
try {
  const { createElement: h } = require('react');
  const { renderToStaticMarkup } = require('react-dom/server');
  const { MemoryRouter, Routes, Route } = require('react-router-dom');
  const { default: Dashboard } = await server.ssrLoadModule('/shell/src/pages/OverviewPage.tsx');
  const { default: Layout } = await server.ssrLoadModule('/shell/src/components/AppLayout.tsx');
  const now = Date.parse('2026-11-16T10:00:00Z');
  const trip = (id, status, hours, capacity, remainingSeats) => ({
    id, status, departureDateTime: hours === null ? null : new Date(now + hours * 3600000).toISOString(),
    passengerCapacity: capacity, remainingSeats,
    stops: [{id:id+'-a',type:'ORIGIN',location:{city:id+' origin'}},{id:id+'-b',type:'DESTINATION',location:{city:'Destination'}}],
  });
  const trips = [trip('Upcoming-one','PLANNED',1,12,8),trip('Upcoming-two','PLANNED',192,10,10),
    trip('Running-trip','IN_PROGRESS',-2,8,3),trip('Draft-trip','DRAFT',null,null,0),
    trip('Finished-trip','COMPLETED',-72,12,0),trip('Cancelled-trip','CANCELLED',24,12,12),
    trip('Overdue-trip','PLANNED',-24,14,14)];
  const booking = (id, t, seats, status='CONFIRMED', payment='UNPAID') => ({id,trip:t,seatCount:seats,status,paymentStatus:payment});
  const data = {trips,
    bookings:[booking('one',trips[0],2),booking('finished',trips[4],3,'CONFIRMED','PAID'),
      booking('cancelled',trips[0],5,'CANCELLED'),booking('running',trips[2],1,'CONFIRMED','PAID'),
      booking('cancelled-trip',trips[5],7)],
    vehicles:[{status:'ACTIVE'},{status:'MAINTENANCE'},{status:'INACTIVE'}],
    packages:[{status:'PENDING'},{status:'APPROVED'},{status:'CANCELLED'}],
    notices:[{id:'n1',title:'TRIP_PUBLISHED',message:'Trip published',read:false,createdAt:new Date(now).toISOString()},
      {id:'n2',title:'BOOKING_CONFIRMED',message:'Booking confirmed',read:false,createdAt:new Date(now-1000).toISOString()},
      {id:'n3',title:'TRIP_COMPLETED',message:'Trip complete',read:true,createdAt:new Date(now-2000).toISOString()}],
    updatedAt:new Date(now).toISOString()};
  function render(role, fixture=data) {
    globalThis.__uiFixture = {now,data:fixture,auth:{user:{role,id:1,firstName:'Test',lastName:'User'},signOut(){}}};
    return renderToStaticMarkup(h(MemoryRouter,{initialEntries:['/dashboard']},h(Routes,null,
      h(Route,{element:h(Layout)},h(Route,{path:'/dashboard',element:h(Dashboard)})))));
  }
  const text = html => html.replace(/<[^>]*>/g,' ').replace(/\s+/g,' ').trim();
  function metric(html, label, count) {
    const cards = [...html.matchAll(/class="metric-link"[^>]*>(.*?)<\/a>/gs)].map(m=>text(m[1]));
    assert.equal(cards.length,4);
    assert.ok(cards.some(card=>card.includes(label+' '+count+' ')), `Expected metric ${label}=${count}`);
  }
  const admin = render('ADMIN');
  metric(admin,'Upcoming departures',2); metric(admin,'Confirmed bookings',2);
  metric(admin,'Active vehicles',1); metric(admin,'Package reviews',1);
  assert.ok(admin.includes('Upcoming-one origin') && admin.includes('Upcoming-two origin'));
  assert.ok(!admin.includes('Overdue-trip origin') && !admin.includes('Cancelled-trip origin'));
  assert.ok(text(admin).includes('Overdue departures Review the trip schedule 1'));
  assert.ok(text(admin).includes('Unpaid bookings Review payment records 1'));
  assert.ok(text(admin).includes('9 / 30'));
  assert.ok(admin.includes('Trip published') && !admin.includes('TRIP_PUBLISHED'));
  assert.ok(admin.match(/<aside.*?<\/aside>/s)[0].includes('Resources'));
  console.log('PASS: admin totals exclude cancelled/completed bookings, overdue and cancelled departures; capacity excludes inactive trips.');
  const driver = render('DRIVER');
  metric(driver,'Upcoming trips',2); metric(driver,'On the road',1);
  metric(driver,'Seats reserved',9); metric(driver,'Completed trips',1);
  const driverNavigation = driver.match(/<aside.*?<\/aside>/s)[0];
  assert.ok(driverNavigation.includes('My trips') && !driverNavigation.includes('Resources') && !driverNavigation.includes('/bookings'));
  console.log('PASS: driver metrics and navigation are scoped to driver workflows.');
  const client = render('CLIENT');
  metric(client,'Upcoming bookings',2); metric(client,'Reserved seats',3);
  metric(client,'Active packages',2); metric(client,'Unread updates',2);
  assert.ok(client.includes('Running-trip origin') && client.includes('Upcoming-one origin'));
  assert.ok(!client.includes('Cancelled-trip origin') && !client.includes('Finished-trip origin'));
  assert.ok(!client.match(/<aside.*?<\/aside>/s)[0].includes('Resources'));
  console.log('PASS: client journeys include in-progress reservations and exclude cancelled/completed journeys.');
  const empty = render('ADMIN',{trips:[],bookings:[],vehicles:[],packages:[],notices:[],updatedAt:data.updatedAt});
  assert.ok(empty.includes('No scheduled departures') && empty.includes('No scheduled capacity') && empty.includes('No updates yet'));
  assert.ok(!empty.includes('NaN') && !empty.includes('Infinity'));
  metric(empty,'Upcoming departures',0);
  console.log('PASS: empty workspace has actionable empty states and safe zero-capacity output.');
} finally {
  await server.close();
  delete globalThis.__uiFixture;
}
