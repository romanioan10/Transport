import { timingSafeEqual } from 'node:crypto';
import { pathToFileURL } from 'node:url';

/** Pure function: accepts an authorized transport snapshot and returns aggregates. */
export function summarize(input) {
  if (!input || typeof input.jobId !== 'string' || !input.trip?.trip?.id ||
      !Array.isArray(input.bookings) || !Array.isArray(input.packages)) {
    throw new Error('Expected jobId, trip details, bookings and packages');
  }
  const bookings = input.bookings.filter(b => b.status === 'CONFIRMED');
  const packages = input.packages.filter(p => p.status === 'APPROVED');
  const number = value => {
    const result = Number(value);
    if (!Number.isFinite(result) || result < 0) throw new Error('Invalid numeric manifest data');
    return result;
  };
  return {
    jobId: input.jobId,
    tripId: input.trip.trip.id,
    passengerSeats: bookings.reduce((sum, b) => sum + number(b.seatCount), 0),
    passengerBookings: bookings.length,
    approvedPackages: packages.length,
    cargoVolumeCm3: packages.reduce((sum, p) => sum + number(p.totalVolumeCm3), 0),
    cargoWeightKg: packages.reduce((sum, p) => sum + number(p.totalWeightKg), 0),
    remainingSeats: number(input.trip.trip.remainingSeats ?? input.trip.trip.availableSeats ?? 0),
    generatedAt: new Date().toISOString(),
  };
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    const expected = Buffer.from(process.env.SERVICE_TOKEN || '');
    const supplied = Buffer.from(process.env.Http_X_Service_Token || '');
    if (expected.length < 32 || supplied.length !== expected.length || !timingSafeEqual(expected, supplied)) {
      throw new Error('Invalid function credential');
    }
    let data = '';
    for await (const chunk of process.stdin) {
      data += chunk;
      if (Buffer.byteLength(data) > 2_000_000) throw new Error('Manifest input exceeds 2 MB');
    }
    process.stdout.write(JSON.stringify(summarize(JSON.parse(data))));
  } catch (error) {
    process.stdout.write(JSON.stringify({ error: error.message }));
    process.exitCode = 1;
  }
}
