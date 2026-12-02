import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { Link, useNavigate, useParams } from "react-router-dom";
import { bookingApi, tripApi, userApi, vehicleApi } from "../../shared/src/support/api/endpoints";
import { useResource } from "../../shared/src/support/hooks/useResource";
import { useToast } from "../../shared/src/support/context/toast";
import { errorMessage, fullName, localInput } from "../../shared/src/support/lib/format";
import {
  Alert,
  ErrorState,
  Loading,
  PageHeading,
  StatusBadge,
} from "../../shared/src/support/components/ui";
import Icon from "../../shared/src/support/components/Icon";
import { trailerApi, packageApi } from "../../shared/src/support/api/operations";
import type { Trailer, Package } from "../../shared/src/support/api/operations";
import type {
  BookingDto,
  LocationDto,
  TripDetailsDto,
  TripPayload,
  UserDto,
  VehicleDto,
} from "../../shared/src/support/types";

interface FormData {
  trailers: Trailer[];
  packages: Package[];
  details: TripDetailsDto | null;
  bookings: BookingDto[];
  drivers: UserDto[];
  vehicles: VehicleDto[];
}
interface StopDraft {
  key: string;
  location: LocationDto;
}
const blankStop = (country = ""): StopDraft => ({
  key: crypto.randomUUID(),
  location: { country, city: "", addressLine: "", label: "" },
});

export default function TripFormPage() {
  const { id } = useParams();
  const loader = useCallback(async (): Promise<FormData> => {
    const [drivers, vehicles, details, bookings, trailers, packages] = await Promise.all([
      userApi.drivers(),
      vehicleApi.list(),
      id ? tripApi.get(id) : Promise.resolve(null),
      id ? bookingApi.forTrip(id) : Promise.resolve([]),
      trailerApi.list(),
      id ? packageApi.forTrip(id) : Promise.resolve([]),
    ]);
    return { drivers, vehicles, details, bookings, trailers, packages };
  }, [id]);
  const resource = useResource(loader);
  return resource.loading ? (
    <Loading label="Loading trip..." />
  ) : resource.error ? (
    <ErrorState message={resource.error} retry={resource.refresh} />
  ) : resource.data ? (
    <TripEditor key={id || "new"} data={resource.data} />
  ) : null;
}

function TripEditor({ data }: { data: FormData }) {
  const [trailer,setTrailer] = useState(data.details?.trailerId || "");
  const original = data.details?.trip;
  const [departure, setDeparture] = useState(
    localInput(original?.departureDateTime || null),
  );
  const [arrival, setArrival] = useState(
    localInput(original?.estimatedArrivalDateTime || null),
  );
  const [driver, setDriver] = useState(
    data.details?.driverId?.toString() || "",
  );
  const [vehicle, setVehicle] = useState(
    data.details?.vehicleId?.toString() || "",
  );
  const [stops, setStops] = useState<StopDraft[]>(
    original?.stops.length
      ? original.stops.map((stop) => ({
          key: stop.id,
          location: { ...stop.location },
        }))
      : [blankStop("Romania"), blankStop("Italy")],
  );
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const navigate = useNavigate();
  const toast = useToast();
  const routeLocked = data.bookings.length > 0 || data.packages.length > 0;
  const vehicleLocked = data.packages.some(p=>p.status==='APPROVED') || data.bookings.some(
    (booking) => booking.status === "CONFIRMED",
  );
  const editable =
    !original || original.status === "DRAFT" || original.status === "PLANNED";
  const selectedVehicle = data.vehicles.find(
    (value) => value.id === Number(vehicle),
  );
  function changeStop(index: number, key: keyof LocationDto, value: string) {
    setStops((previous) =>
      previous.map((stop, position) =>
        position === index
          ? { ...stop, location: { ...stop.location, [key]: value } }
          : stop,
      ),
    );
  }
  function moveStop(index: number, direction: number) {
    setStops((previous) => {
      const next = [...previous];
      [next[index], next[index + direction]] = [
        next[index + direction],
        next[index],
      ];
      return next;
    });
  }
  async function submit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      if ((driver || vehicle) && (!departure || !arrival))
        throw new Error(
          "Add both departure and arrival times before assigning a driver or vehicle.",
        );
      if (departure && arrival && new Date(arrival) <= new Date(departure))
        throw new Error("Arrival needs to be after departure.");
      const keepTime = (current: string, prior: string | null | undefined) =>
        current === localInput(prior || null)
          ? prior || null
          : current
            ? new Date(current).toISOString()
            : null;
      const payload: TripPayload = {
        trailerId: trailer || null,
        departureDateTime: keepTime(departure, original?.departureDateTime),
        estimatedArrivalDateTime: keepTime(
          arrival,
          original?.estimatedArrivalDateTime,
        ),
        driverId: driver ? Number(driver) : null,
        vehicleId: vehicle ? Number(vehicle) : null,
        stops: routeLocked
          ? original!.stops.map(({ stopOrder, type, location }) => ({
              stopOrder,
              type,
              location,
            }))
          : stops
              .map((stop, index) => ({
                stopOrder: index,
                type:
                  index === 0
                    ? ("ORIGIN" as const)
                    : index === stops.length - 1
                      ? ("DESTINATION" as const)
                      : ("INTERMEDIATE" as const),
                location: {
                  ...stop.location,
                  label: stop.location.label || null,
                },
              }))
              .filter(
                (stop) =>
                  stop.location.city ||
                  stop.location.addressLine ||
                  stop.location.label,
              ),
      };
      const result = original
        ? await tripApi.update(original.id, payload)
        : await tripApi.create(payload);
      toast(
        original
          ? "Trip details updated."
          : "Draft saved. Review the details before publishing.",
      );
      navigate(`/trips/${result.trip.id}`, { replace: true });
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  if (!editable)
    return (
      <ErrorState
        message="This trip is no longer editable. You can still view its journey details."
        retry={() => navigate(`/trips/${original!.id}`)}
      />
    );
  return (
    <div className="page-stack">
      <Link
        className="back-link"
        to={original ? `/trips/${original.id}` : "/trips"}
      >
        <Icon name="back" size={17} />
        Back to {original ? "trip" : "trips"}
      </Link>
      <PageHeading
        eyebrow="A GOOD JOURNEY STARTS WITH A PLAN"
        title={original ? "Edit trip" : "Create trip"}
        description="Add a route, schedule, and resources. You can save an incomplete draft."
        actions={<StatusBadge status={original?.status || "DRAFT"} />}
      />
      <form className="trip-editor" onSubmit={submit}>
        <div className="editor-main">
          <section className="panel">
            <div className="form-section-heading">
              <span className="step-number">01</span>
              <div>
                <h2>Route</h2>
                <p>Add an origin, a destination, and optional stops.</p>
              </div>
            </div>
            {routeLocked && (
              <div className="info-note">
                <Icon name="info" size={18} />
                This trip has booking or package history. Its route and schedule are
                preserved.
              </div>
            )}
            <div className="stop-editor-list">
              {stops.map((stop, index) => {
                const required = !!(
                  stop.location.city ||
                  stop.location.addressLine ||
                  stop.location.label
                );
                return (
                  <fieldset
                    className="stop-editor"
                    key={stop.key}
                    disabled={routeLocked || pending}
                  >
                    <legend>
                      <span
                        className={`stop-marker ${index > 0 && index < stops.length - 1 ? "middle" : ""}`}
                      />
                      {index === 0
                        ? "Starting point"
                        : index === stops.length - 1
                          ? "Destination"
                          : `Stop ${index}`}
                    </legend>
                    <div className="form form-row">
                      <label>
                        City
                        <input
                          required={required}
                          maxLength={100}
                          placeholder={
                            index === 0
                              ? "e.g. Cluj-Napoca"
                              : index === stops.length - 1
                                ? "e.g. Bologna"
                                : "Add a city"
                          }
                          value={stop.location.city}
                          onChange={(event) =>
                            changeStop(index, "city", event.target.value)
                          }
                        />
                      </label>
                      <label>
                        Country
                        <input
                          required={required}
                          maxLength={100}
                          list="countries"
                          value={stop.location.country}
                          onChange={(event) =>
                            changeStop(index, "country", event.target.value)
                          }
                          placeholder="Country"
                        />
                      </label>
                      <label className="span-two">
                        Meeting point / address
                        <input
                          required={required}
                          maxLength={255}
                          value={stop.location.addressLine}
                          onChange={(event) =>
                            changeStop(index, "addressLine", event.target.value)
                          }
                          placeholder="A clear, easy-to-find meeting point"
                        />
                      </label>
                      <details className="optional-fields">
                        <summary>
                          Optional location label
                          {stop.location.label ? " (set)" : ""}
                        </summary>
                        <label>
                          Label
                          <input
                            maxLength={100}
                            value={stop.location.label || ""}
                            onChange={(event) =>
                              changeStop(index, "label", event.target.value)
                            }
                            placeholder="e.g. Main entrance"
                          />
                        </label>
                      </details>
                    </div>
                    {index > 0 && index < stops.length - 1 && (
                      <div className="stop-actions">
                        <button
                          type="button"
                          className="btn ghost small"
                          disabled={index === 1}
                          onClick={() => moveStop(index, -1)}
                          aria-label={`Move stop ${index} up`}
                        >
                          <Icon name="up" size={15} />
                          Move up
                        </button>
                        <button
                          type="button"
                          className="btn ghost small"
                          disabled={index === stops.length - 2}
                          onClick={() => moveStop(index, 1)}
                          aria-label={`Move stop ${index} down`}
                        >
                          <Icon name="down" size={15} />
                          Move down
                        </button>
                        <button
                          type="button"
                          className="btn ghost small danger-text"
                          onClick={() =>
                            setStops((previous) =>
                              previous.filter(
                                (value) => value.key !== stop.key,
                              ),
                            )
                          }
                        >
                          <Icon name="x" size={15} />
                          Remove stop
                        </button>
                      </div>
                    )}
                  </fieldset>
                );
              })}
            </div>
            <datalist id="countries">
              {[
                "Romania",
                "Italy",
                "Hungary",
                "Austria",
                "Germany",
                "France",
                "Slovenia",
                "Croatia",
              ].map((country) => (
                <option key={country} value={country} />
              ))}
            </datalist>
            {!routeLocked && (
              <button
                className="btn secondary dashed full-width"
                type="button"
                disabled={pending || stops.length >= 50}
                onClick={() =>
                  setStops((previous) => [
                    ...previous.slice(0, -1),
                    blankStop(),
                    previous[previous.length - 1],
                  ])
                }
              >
                <Icon name="plus" size={17} />
                Add an intermediate stop
              </button>
            )}
          </section>
          <section className="panel">
            <div className="form-section-heading">
              <span className="step-number peach">02</span>
              <div>
                <h2>Schedule</h2>
                <p>Enter departure and estimated arrival times.</p>
              </div>
            </div>
            <div className="form form-row">
              <label>
                Departure
                <input
                  type="datetime-local"
                  value={departure}
                  onChange={(event) => setDeparture(event.target.value)}
                  disabled={routeLocked || pending}
                  required={!!(driver || vehicle)}
                />
              </label>
              <label>
                Estimated arrival
                <input
                  type="datetime-local"
                  value={arrival}
                  onChange={(event) => setArrival(event.target.value)}
                  disabled={routeLocked || pending}
                  required={!!(driver || vehicle)}
                />
              </label>
            </div>
            <p className="field-hint">
              Times are shown in your local time zone:{" "}
              {Intl.DateTimeFormat().resolvedOptions().timeZone}.
            </p>
          </section>
          <section className="panel">
            <div className="form-section-heading">
              <span className="step-number lavender">03</span>
              <div>
                <h2>Driver, vehicle and trailer</h2>
                <p>Assign resources now or complete them later.</p>
              </div>
            </div>
            <div className="form form-row">
              <label>
                Driver
                <select
                  value={driver}
                  disabled={pending}
                  onChange={(event) => setDriver(event.target.value)}
                >
                  <option value="">Assign a driver later</option>
                  {data.drivers
                    .filter(
                      (value) =>
                        value.status === "ACTIVE" ||
                        value.id === Number(driver),
                    )
                    .map((value) => (
                      <option key={value.id} value={value.id}>
                        {fullName(value)}
                        {value.status !== "ACTIVE" ? " (disabled)" : ""}
                      </option>
                    ))}
                </select>
              </label>
              <label>
                Vehicle
                <select
                  value={vehicle}
                  disabled={vehicleLocked || pending}
                  onChange={(event) => setVehicle(event.target.value)}
                >
                  <option value="">Choose a vehicle later</option>
                  {data.vehicles
                    .filter(
                      (value) => value.active || value.id === Number(vehicle),
                    )
                    .map((value) => (
                      <option key={value.id} value={value.id}>
                        {value.licensePlate} · {value.passengerCapacity} seats
                        {!value.active ? " (inactive)" : ""}
                      </option>
                    ))}
                </select>
              </label>
            </div>
            {vehicleLocked && (
              <p className="field-hint">
                Confirmed bookings or approved packages keep resources and saved capacity in
                place.
              </p>
            )}
            <label className="form">Optional trailer
              <select value={trailer} disabled={pending || vehicleLocked} onChange={e=>setTrailer(e.target.value)}>
                <option value="">No trailer</option>
                {data.trailers.filter(t=>t.status==='ACTIVE'||t.id===trailer).map(t=><option key={t.id} value={t.id}>{t.registrationNumber} · {t.volumeCapacityCm3/1000000} m³ · {t.weightCapacityKg} kg</option>)}
              </select>
            </label>
            {selectedVehicle && (
              <div className="resource-preview">
                <span className="round-icon">
                  <Icon name="truck" />
                </span>
                <div>
                  <strong>{selectedVehicle.model}</strong>
                  <p>{selectedVehicle.licensePlate}</p>
                </div>
                <span className="capacity-pill">
                  <Icon name="seat" size={16} />
                  {vehicleLocked
                    ? original?.passengerCapacity
                    : selectedVehicle.passengerCapacity}{" "}
                  passenger seats
                </span>
              </div>
            )}
          </section>
          {error && <Alert>{error}</Alert>}
          <div className="editor-actions">
            <Link
              className="btn secondary"
              to={original ? `/trips/${original.id}` : "/trips"}
            >
              Cancel
            </Link>
            <button className="btn primary" disabled={pending}>
              {pending
                ? "Saving your trip…"
                : original
                  ? "Save changes"
                  : "Save trip draft"}
              <Icon name="arrow" size={17} />
            </button>
          </div>
        </div>
      </form>
    </div>
  );
}
