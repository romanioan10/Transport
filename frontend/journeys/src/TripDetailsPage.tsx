import ManifestButton from './ManifestButton';
import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { Link, useLocation, useNavigate, useParams } from "react-router-dom";
import { bookingApi, tripApi, vehicleApi } from "../../shared/src/support/api/endpoints";
import { useAuth } from "../../shared/src/support/context/auth";
import { useToast } from "../../shared/src/support/context/toast";
import { useResource } from "../../shared/src/support/hooks/useResource";
import {
  dateTime,
  destination,
  duration,
  errorMessage,
  fullName,
  origin,
  routeName,
} from "../../shared/src/support/lib/format";
import {
  Alert,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Loading,
  PageHeading,
  RouteTimeline,
  StatusBadge,
} from "../../shared/src/support/components/ui";
import Icon from "../../shared/src/support/components/Icon";
import type {
  BookingDto,
  TripDetailsDto,
  TripDto,
  TripStatus,
  VehicleDto,
} from "../../shared/src/support/types";

export default function TripDetailsPage() {
  const { id } = useParams();
  const { user, status } = useAuth();
  const role = user?.role;
  const management = role === "ADMIN" || role === "DRIVER";
  const [target, setTarget] = useState<TripStatus | null>(null);
  const [pending, setPending] = useState(false);
  const toast = useToast();
  const loader = useCallback(async () => {
    if (status === "loading") return null;
    if (!management)
      return {
        trip: await tripApi.availableById(id!),
        details: null as TripDetailsDto | null,
        bookings: [] as BookingDto[],
        vehicle: null as VehicleDto | null,
      };
    const [details, bookings] = await Promise.all([
      tripApi.get(id!),
      bookingApi.forTrip(id!),
    ]);
    const vehicle = role === "ADMIN" && details.vehicleId
      ? await vehicleApi.getById(details.vehicleId)
      : null;
    return { trip: details.trip, details, bookings, vehicle };
  }, [id, management, status, role]);
  const resource = useResource(loader);
  const data = resource.data;
  async function updateStatus() {
    if (!target) return;
    setPending(true);
    try {
      await tripApi.status(id!, target);
      toast(
        target === "PLANNED"
          ? "Trip published."
          : target === "CANCELLED"
            ? "Trip cancelled. Its confirmed bookings have been cancelled too."
            : target === "IN_PROGRESS"
              ? "Trip started."
              : "Trip completed.",
      );
      setTarget(null);
      resource.refresh();
    } catch (error) {
      toast(errorMessage(error), "error");
    } finally {
      setPending(false);
    }
  }
  if (resource.loading || status === "loading")
    return <Loading label="Loading trip..." />;
  if (resource.error)
    return (
      <div className="page-stack">
        <Link className="back-link" to="/trips">
          <Icon name="back" size={16} />
          Back to trips
        </Link>
        <ErrorState message={resource.error} retry={resource.refresh} />
      </div>
    );
  if (!data) return null;
  const { trip, details, bookings, vehicle } = data;
  const active = bookings.filter((booking) => booking.status === "CONFIRMED");
  const reserved = Math.max(
    0,
    (trip.passengerCapacity || 0) - trip.remainingSeats,
  );
  const terminal = trip.status === "CANCELLED" || trip.status === "COMPLETED";
  return (
    <div className="page-stack">
      <Link className="back-link" to="/trips">
        <Icon name="back" size={16} />
        Back to trips
      </Link>
      {management && <ManifestButton tripId={trip.id} />}
      <PageHeading
        eyebrow="EVERY STOP HAS A STORY"
        title={routeName(trip)}
        description={dateTime(trip.departureDateTime)}
        actions={
          <>
            <StatusBadge status={trip.status} />
            {role === "ADMIN" && !terminal && trip.status !== "IN_PROGRESS" && (
              <Link
                className="btn secondary small"
                to={`/trips/${trip.id}/edit`}
              >
                <Icon name="edit" size={16} />
                Edit trip
              </Link>
            )}
          </>
        }
      />
      {role==='CLIENT' && trip.status==='PLANNED' && <Link className="btn secondary" to={`/packages?trip=${trip.id}`}>Send a package on this trip</Link>}
      {management && details && <section className="panel"><div className="section-heading"><h2>Cargo capacity</h2><Link className="btn secondary small" to={`/packages?trip=${trip.id}`}>Package manifest</Link></div><div className="cargo-summary"><span><strong>{(details.remainingCargoVolumeCm3/1000000).toLocaleString()} m³</strong> remaining volume</span><span><strong>{details.remainingCargoWeightKg.toLocaleString()} kg</strong> remaining usable weight</span></div></section>}
      <div className="trip-detail-banner">
        <span>
          <Icon name="calendar" />
          {dateTime(trip.departureDateTime)}
        </span>
        <span>
          <Icon name="clock" />
          {duration(trip)}
        </span>
        <span>
          <Icon name="pin" />
          {trip.stops.length} stops
        </span>
        <span>
          <Icon name="seat" />
          {trip.remainingSeats} seats available
        </span>
      </div>
      <div className="detail-grid">
        <div className="page-stack">
          <section className="panel">
            <div className="section-heading">
              <div>
                <span className="eyebrow">FROM HERE TO THERE</span>
                <h2>Route and stops</h2>
              </div>
              <span className="round-icon">
                <Icon name="route" />
              </span>
            </div>
            {trip.stops.length ? (
              <RouteTimeline trip={trip} />
            ) : (
              <EmptyState
                title="No stops added"
                description="Edit this draft to add a starting point and destination."
              />
            )}
          </section>
          {management && (
            <section className="panel">
              <div className="section-heading">
                <div>
                  <span className="eyebrow">THE PEOPLE ON BOARD</span>
                  <h2>
                    Passengers{" "}
                    <span className="count-pill">
                      {active.reduce(
                        (sum, booking) => sum + booking.seatCount,
                        0,
                      )}
                    </span>
                  </h2>
                </div>
              </div>
              {active.length ? (
                <div className="table-scroll">
                  <table>
                    <thead>
                      <tr>
                        <th>Passenger / contact</th>
                        <th>Journey</th>
                        <th>Seats</th>
                      </tr>
                    </thead>
                    <tbody>
                      {active.map((booking) => (
                        <tr key={booking.id}>
                          <td>
                            <strong>{fullName(booking.client)}</strong>
                            <small>{booking.client.email}</small>
                            {booking.client.phoneNumber && (
                              <a
                                className="contact-link"
                                href={`tel:${booking.client.phoneNumber}`}
                              >
                                {booking.client.phoneNumber}
                              </a>
                            )}
                          </td>
                          <td>
                            {
                              trip.stops.find(
                                (stop) => stop.id === booking.pickupStopId,
                              )?.location.city
                            }{" "}
                            <span className="muted">→</span>{" "}
                            {
                              trip.stops.find(
                                (stop) => stop.id === booking.dropOffStopId,
                              )?.location.city
                            }
                            {booking.notes && <small>{booking.notes}</small>}
                          </td>
                          <td>
                            <span className="capacity-pill">
                              {booking.seatCount}
                            </span>
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              ) : (
                <EmptyState
                  icon="ticket"
                  title="No confirmed passengers"
                  description="Confirmed passenger bookings will appear here."
                />
              )}
            </section>
          )}
        </div>
        <aside className="page-stack detail-aside">
          {management ? (
            <>
              <section className="panel">
                <span className="eyebrow">READY FOR THE ROAD</span>
                <h2>Trip details</h2>
                <div className="detail-stat">
                  <span>Passenger capacity</span>
                  <strong>{trip.passengerCapacity ?? "—"}</strong>
                </div>
                <div className="detail-stat">
                  <span>Reserved seats</span>
                  <strong>{reserved}</strong>
                </div>
                <div
                  className="capacity-meter"
                  role="progressbar"
                  aria-label="Reserved passenger seats"
                  aria-valuemin={0}
                  aria-valuemax={trip.passengerCapacity || 1}
                  aria-valuenow={reserved}
                >
                  <span
                    style={{
                      width: `${trip.passengerCapacity ? Math.min(100, (reserved / trip.passengerCapacity) * 100) : 0}%`,
                    }}
                  />
                </div>
                <p className="field-hint">
                  {trip.remainingSeats} seats still available
                </p>
                <div className="resource-row">
                  <span className="round-icon peach">
                    <Icon name="user" />
                  </span>
                  <div>
                    <small>Driver</small>
                    <strong>{fullName(details?.driver)}</strong>
                  </div>
                </div>
                <div className="resource-row">
                  <span className="round-icon lavender">
                    <Icon name="truck" />
                  </span>
                  <div>
                    <small>Vehicle</small>
                    <strong>{vehicle?.licensePlate || "Not assigned"}</strong>
                    {vehicle && <small>{vehicle.model}</small>}
                  </div>
                </div>
                <div className="action-stack">
                  {role === "ADMIN" && trip.status === "DRAFT" && (
                    <button
                      className="btn primary full-width"
                      onClick={() => setTarget("PLANNED")}
                    >
                      <Icon name="check" />
                      Publish trip
                    </button>
                  )}
                  {trip.status === "PLANNED" && (
                    <button
                      className="btn primary full-width"
                      onClick={() => setTarget("IN_PROGRESS")}
                    >
                      <Icon name="route" />
                      Start journey
                    </button>
                  )}
                  {trip.status === "IN_PROGRESS" && (
                    <button
                      className="btn primary full-width"
                      onClick={() => setTarget("COMPLETED")}
                    >
                      <Icon name="check" />
                      Complete journey
                    </button>
                  )}
                  {role === "ADMIN" && !terminal && (
                    <button
                      className="btn ghost danger-text full-width"
                      onClick={() => setTarget("CANCELLED")}
                    >
                      Cancel this trip
                    </button>
                  )}
                </div>
              </section>
              <div className="info-note">
                <Icon name="info" size={18} />
                <span>
                  {trip.status === "DRAFT"
                    ? "Drafts are just for your team. Publish when the route, schedule, and resources are ready."
                    : "Saved trip capacities stay consistent for your passengers, even when fleet details change."}
                </span>
              </div>
            </>
          ) : (
            <BookingForm trip={trip} />
          )}
        </aside>
      </div>
      {target && (
        <ConfirmDialog
          destructive={target === "CANCELLED"}
          title={
            target === "CANCELLED"
              ? "Cancel this journey?"
              : target === "PLANNED"
                ? "Publish this trip?"
                : target === "IN_PROGRESS"
                  ? "Start this trip?"
                  : "Complete this trip?"
          }
          description={
            target === "CANCELLED"
              ? "This cancels the trip and every confirmed booking on it. This action cannot be undone."
              : target === "PLANNED"
                ? "We'll check the route, schedule, and resources, then make this trip available for passengers to book."
                : target === "IN_PROGRESS"
                  ? "Starting the journey closes it to new passenger bookings."
                  : "This closes the journey and keeps it in your trip history."
          }
          label={
            target === "CANCELLED"
              ? "Cancel trip"
              : target === "PLANNED"
                ? "Publish trip"
                : target === "IN_PROGRESS"
                  ? "Start journey"
                  : "Complete journey"
          }
          onClose={() => setTarget(null)}
          onConfirm={() => void updateStatus()}
          busy={pending}
        />
      )}
    </div>
  );
}

function BookingForm({ trip }: { trip: TripDto }) {
  const { user } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const toast = useToast();
  const [pickup, setPickup] = useState(trip.stops[0]?.id || "");
  const [dropOff, setDropOff] = useState(trip.stops.at(-1)?.id || "");
  const [count, setCount] = useState(1);
  const [notes, setNotes] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const order = trip.stops.find((stop) => stop.id === pickup)?.stopOrder ?? -1;
  function choosePickup(value: string) {
    setPickup(value);
    const next = trip.stops.find((stop) => stop.id === value)?.stopOrder ?? -1;
    if (
      (trip.stops.find((stop) => stop.id === dropOff)?.stopOrder ?? -1) <= next
    )
      setDropOff(trip.stops.find((stop) => stop.stopOrder > next)?.id || "");
  }
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!user) {
      navigate("/login", { state: { from: location.pathname } });
      return;
    }
    setPending(true);
    setError("");
    try {
      await bookingApi.create({
        tripId: trip.id,
        pickupStopId: pickup,
        dropOffStopId: dropOff,
        seatCount: count,
        notes,
      });
      toast(
        `You're booked! ${count === 1 ? "Your seat is" : "Your seats are"} confirmed for ${origin(trip)} to ${destination(trip)}.`,
      );
      navigate("/bookings");
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  return (
    <section className="panel reservation-panel">
      <span className="eyebrow">YOUR PLACE ON THE JOURNEY</span>
      <h2>Book seats</h2>
      <div
        className={`availability-callout ${trip.remainingSeats === 0 ? "sold-out" : ""}`}
      >
        <Icon name="seat" />
        <strong>{trip.remainingSeats}</strong>
        <span>seats available</span>
      </div>
      <form className="form" onSubmit={submit}>
        <label>
          Pickup stop
          <select
            required
            value={pickup}
            onChange={(event) => choosePickup(event.target.value)}
          >
            {trip.stops.slice(0, -1).map((stop) => (
              <option key={stop.id} value={stop.id}>
                {stop.location.city} ·{" "}
                {stop.location.label || stop.location.addressLine}
              </option>
            ))}
          </select>
        </label>
        <label>
          Drop-off stop
          <select
            required
            value={dropOff}
            onChange={(event) => setDropOff(event.target.value)}
          >
            {trip.stops
              .filter((stop) => stop.stopOrder > order)
              .map((stop) => (
                <option key={stop.id} value={stop.id}>
                  {stop.location.city} ·{" "}
                  {stop.location.label || stop.location.addressLine}
                </option>
              ))}
          </select>
        </label>
        <label>
          Passengers
          <input
            type="number"
            min={1}
            max={Math.max(1, trip.remainingSeats)}
            step={1}
            required
            value={count}
            onChange={(event) => setCount(Number(event.target.value))}
          />
        </label>
        <label>
          Anything we should know? <span className="optional">optional</span>
          <textarea
            rows={3}
            maxLength={2000}
            value={notes}
            onChange={(event) => setNotes(event.target.value)}
            placeholder="A short note for your journey"
          />
        </label>
        {error && <Alert>{error}</Alert>}
        <button
          className="btn primary full-width"
          disabled={pending || trip.remainingSeats === 0}
        >
          {pending
            ? "Reserving your place…"
            : trip.remainingSeats === 0
              ? "This trip is fully booked"
              : !user
                ? "Sign in to reserve"
                : `Reserve ${count === 1 ? "my seat" : `${count} seats`}`}
          <Icon name="arrow" size={17} />
        </button>
      </form>
      <p className="reservation-note">
        <Icon name="info" size={16} />
        Your booking is confirmed when seats are available. Your fare will be
        added by the team.
      </p>
    </section>
  );
}
