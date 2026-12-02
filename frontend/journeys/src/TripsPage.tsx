import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { tripApi } from "../../shared/src/support/api/endpoints";
import { useAuth } from "../../shared/src/support/context/auth";
import { useResource } from "../../shared/src/support/hooks/useResource";
import { fullName, localInput, routeName } from "../../shared/src/support/lib/format";
import {
  EmptyState,
  ErrorState,
  Loading,
  PageHeading,
  SearchField,
  TripCard,
} from "../../shared/src/support/components/ui";
import Icon from "../../shared/src/support/components/Icon";
import type { TripDetailsDto, TripStatus } from "../../shared/src/support/types";

export default function TripsPage() {
  const { user, status: authStatus } = useAuth();
  const role = user?.role;
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState<TripStatus | "ALL">("ALL");
  const [departure, setDeparture] = useState("");
  const [seats, setSeats] = useState(1);
  const loader = useCallback(async () => {
    if (authStatus === "loading") return null;
    if (role === "ADMIN") return tripApi.list();
    if (role === "DRIVER") return tripApi.mine();
    return (await tripApi.available()).map(
      (trip) =>
        ({
          trip,
          driverId: null,
          vehicleId: null,
          driver: null,
        }) as TripDetailsDto,
    );
  }, [role, authStatus]);
  const resource = useResource(loader);
  const management = role === "ADMIN" || role === "DRIVER";
  const filtered = (resource.data || []).filter(({ trip, driver }) => {
    const text =
      routeName(trip) +
      " " +
      trip.stops.map((stop) => stop.location.country).join(" ") +
      (management ? " " + fullName(driver) : "");
    const matchesDate =
      !departure ||
      (!!trip.departureDateTime &&
        localInput(trip.departureDateTime).slice(0, 10) === departure);
    return (
      text.toLowerCase().includes(search.toLowerCase()) &&
      matchesDate &&
      (status === "ALL" || trip.status === status) &&
      (management || trip.remainingSeats >= seats)
    );
  });
  return (
    <div className="page-stack">
      <PageHeading
        title={role === "DRIVER" ? "My trips" : "Trips"}
        description={
          role === "ADMIN"
            ? "Create, schedule, and manage trips."
            : role === "DRIVER"
              ? "View your assigned trips and passenger lists."
              : "Find a route and reserve your seats."
        }
        actions={
          role === "ADMIN" ? (
            <Link className="btn primary" to="/trips/new">
              <Icon name="plus" size={18} />
              Create trip
            </Link>
          ) : undefined
        }
      />
      <div className="filter-panel">
        <SearchField
          value={search}
          onChange={setSearch}
          placeholder="Search routes?"
        />
        <label className="filter-field">
          <span>Departure date</span>
          <input
            type="date"
            value={departure}
            onChange={(event) => setDeparture(event.target.value)}
          />
        </label>
        {management ? (
          <label className="filter-field">
            <span>Status</span>
            <select
              value={status}
              onChange={(event) =>
                setStatus(event.target.value as TripStatus | "ALL")
              }
            >
              <option value="ALL">All statuses</option>
              <option value="DRAFT">Draft</option>
              <option value="PLANNED">Scheduled</option>
              <option value="IN_PROGRESS">In progress</option>
              <option value="COMPLETED">Completed</option>
              <option value="CANCELLED">Cancelled</option>
            </select>
          </label>
        ) : (
          <label className="filter-field">
            <span>Seats needed (0 for packages)</span>
            <input
              type="number"
              min={0}
              step={1}
              value={seats}
              onChange={(event) =>
                setSeats(Math.max(0, Number(event.target.value) || 0))
              }
            />
          </label>
        )}
        {(search || departure || seats !== 1 || status !== "ALL") && (
          <button
            className="btn ghost small"
            onClick={() => {
              setSearch("");
              setDeparture("");
              setSeats(1);
              setStatus("ALL");
            }}
          >
            Clear filters
          </button>
        )}
      </div>
      {resource.loading || authStatus === "loading" ? (
        <Loading label="Loading trips..." />
      ) : resource.error ? (
        <ErrorState message={resource.error} retry={resource.refresh} />
      ) : (
        <>
          <p className="results-summary">
            {filtered.length} {filtered.length === 1 ? "trip" : "trips"}
          </p>
          {filtered.length ? (
            <div className="trip-grid">
              {filtered.map(({ trip }) => (
                <TripCard key={trip.id} trip={trip} />
              ))}
            </div>
          ) : (
            <section className="panel">
              <EmptyState
                title={
                  resource.data?.length
                    ? "No matching trips"
                    : "No trips available"
                }
                description={
                  resource.data?.length
                    ? "Change or clear your filters to see more trips."
                    : role === "ADMIN"
                      ? "Create a draft, then publish it when the details are ready."
                      : "Scheduled trips will appear here."
                }
                action={
                  role === "ADMIN" && !resource.data?.length ? (
                    <Link to="/trips/new" className="btn primary">
                      Create trip
                    </Link>
                  ) : undefined
                }
              />
            </section>
          )}
        </>
      )}
    </div>
  );
}
