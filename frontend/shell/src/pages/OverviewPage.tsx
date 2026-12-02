import { useCallback, useState } from "react";
import { Link } from "react-router-dom";
import { bookingApi, tripApi, vehicleApi } from "../api/endpoints";
import { notificationApi, packageApi } from "../api/operations";
import type { Notice, Package } from "../api/operations";
import { useAuth } from "../context/auth";
import { useResource } from "../hooks/useResource";
import { useNow } from "../hooks/useNow";
import { date, dateTime, destination, origin, time } from "../lib/format";
import { EmptyState, ErrorState, Loading, PageHeading, StatCard, StatusBadge } from "../components/ui";
import Icon from "../components/Icon";
import type { IconName } from "../components/Icon";
import type { BookingDto, TripDto, VehicleDto } from "../types";

interface OverviewData {
  trips: TripDto[];
  bookings: BookingDto[];
  vehicles: VehicleDto[];
  packages: Package[];
  notices: Notice[];
  updatedAt: string;
}
type BoardFilter = "upcoming" | "week" | "running" | "available";
type AttentionItem = { label: string; detail: string; count: number; to: string; icon: IconName };

export default function OverviewPage() {
  const { user } = useAuth();
  const role = user!.role;
  const now = useNow();
  const [filter, setFilter] = useState<BoardFilter>("upcoming");
  const loader = useCallback(async (): Promise<OverviewData> => {
    if (role === "ADMIN") {
      const [trips, bookings, vehicles, packages, notices] = await Promise.all([
        tripApi.list(), bookingApi.list(), vehicleApi.list(), packageApi.list(), notificationApi.list(),
      ]);
      return { trips: trips.map((value) => value.trip), bookings, vehicles, packages, notices, updatedAt: new Date().toISOString() };
    }
    if (role === "DRIVER") {
      const [trips, notices] = await Promise.all([tripApi.mine(), notificationApi.list()]);
      return { trips: trips.map((value) => value.trip), bookings: [], vehicles: [], packages: [], notices, updatedAt: new Date().toISOString() };
    }
    const [trips, bookings, packages, notices] = await Promise.all([
      tripApi.available(), bookingApi.mine(), packageApi.list(), notificationApi.list(),
    ]);
    return { trips, bookings, vehicles: [], packages, notices, updatedAt: new Date().toISOString() };
  }, [role]);
  const resource = useResource(loader);
  const data = resource.data;
  const trips = data?.trips || [];
  const bookings = data?.bookings || [];
  const upcoming = trips.filter((trip) => trip.status === "PLANNED" && trip.departureDateTime && Date.parse(trip.departureDateTime) > now)
    .sort((a, b) => Date.parse(a.departureDateTime!) - Date.parse(b.departureDateTime!));
  const running = trips.filter((trip) => trip.status === "IN_PROGRESS");
  const drafts = trips.filter((trip) => trip.status === "DRAFT").length;
  const overdue = trips.filter((trip) => trip.status === "PLANNED" && trip.departureDateTime && Date.parse(trip.departureDateTime) <= now).length;
  const activeBookings = bookings.filter((booking) => booking.status === "CONFIRMED" && !["COMPLETED", "CANCELLED"].includes(booking.trip.status));
  const clientUpcoming = activeBookings.filter((booking) => booking.trip.status === "IN_PROGRESS" ||
    (booking.trip.departureDateTime && Date.parse(booking.trip.departureDateTime) > now))
    .sort((a, b) => Date.parse(a.trip.departureDateTime!) - Date.parse(b.trip.departureDateTime!));
  const pendingPackages = data?.packages.filter((item) => item.status === "PENDING").length || 0;
  const unpaid = activeBookings.filter((booking) => booking.paymentStatus === "UNPAID").length;
  const activeVehicles = data?.vehicles.filter((vehicle) => vehicle.status === "ACTIVE").length || 0;
  const maintenance = data?.vehicles.filter((vehicle) => vehicle.status === "MAINTENANCE").length || 0;
  const unread = data?.notices.filter((notice) => !notice.read).length || 0;
  const operatingTrips = [...upcoming, ...running];
  const capacity = operatingTrips.reduce((total, trip) => total + (trip.passengerCapacity || 0), 0);
  const reserved = operatingTrips.reduce((total, trip) => total + Math.max(0, (trip.passengerCapacity || 0) - trip.remainingSeats), 0);
  const occupancy = capacity ? Math.min(100, Math.round(reserved / capacity * 100)) : 0;
  const attention: AttentionItem[] = (role === "ADMIN" ? [
    { label: "Package requests", detail: "Awaiting cargo review", count: pendingPackages, to: "/packages", icon: "package" as const },
    { label: "Overdue departures", detail: "Review the trip schedule", count: overdue, to: "/trips", icon: "clock" as const },
    { label: "Trips in draft", detail: "Complete details and publish", count: drafts, to: "/trips", icon: "edit" as const },
    { label: "Unpaid bookings", detail: "Review payment records", count: unpaid, to: "/bookings", icon: "payment" as const },
    { label: "Vehicles in maintenance", detail: "Review fleet availability", count: maintenance, to: "/fleet", icon: "truck" as const },
  ] : role === "DRIVER" ? [
    { label: "Trips on the road", detail: "Open your active manifests", count: running.length, to: "/trips", icon: "route" as const },
    { label: "Departures to review", detail: "Scheduled departure has passed", count: overdue, to: "/trips", icon: "clock" as const },
    { label: "Unread updates", detail: "Changes and notifications", count: unread, to: "/notifications", icon: "bell" as const },
  ] : [
    { label: "Unpaid bookings", detail: "Review your payment details", count: unpaid, to: "/bookings", icon: "payment" as const },
    { label: "Pending packages", detail: "Requests awaiting approval", count: pendingPackages, to: "/packages", icon: "package" as const },
    { label: "Unread updates", detail: "The latest on your journeys", count: unread, to: "/notifications", icon: "bell" as const },
  ]).filter((item) => item.count > 0);
  const boardTrips = filter === "running" ? running : filter === "week"
    ? upcoming.filter((trip) => Date.parse(trip.departureDateTime!) < now + 7 * 86_400_000) : upcoming;
  const boardRows = role === "CLIENT" && filter !== "available"
    ? clientUpcoming.map((booking) => ({ key: booking.id, trip: booking.trip, seats: booking.seatCount, to: "/bookings", reserved: true }))
    : boardTrips.map((trip) => ({ key: trip.id, trip, seats: trip.remainingSeats, to: `/trips/${trip.id}`, reserved: false }));
  const latest = [...(data?.notices || [])].sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt)).slice(0, 3);
  const tripStatuses = ["DRAFT", "PLANNED", "IN_PROGRESS", "COMPLETED", "CANCELLED"] as const;
  const metrics: { label: string; value: number; icon: IconName; detail: string; to: string }[] = role === "ADMIN" ? [
    { label: "Upcoming departures", value: upcoming.length, icon: "route", detail: `${running.length} trips currently on the road`, to: "/trips" },
    { label: "Confirmed bookings", value: activeBookings.length, icon: "ticket", detail: "Across scheduled and active trips", to: "/bookings" },
    { label: "Active vehicles", value: activeVehicles, icon: "truck", detail: `${maintenance} in maintenance · ${data?.vehicles.length || 0} total`, to: "/fleet" },
    { label: "Package reviews", value: pendingPackages, icon: "package", detail: "Requests awaiting your approval", to: "/packages" },
  ] : role === "DRIVER" ? [
    { label: "Upcoming trips", value: upcoming.length, icon: "calendar", detail: "Your scheduled assignments", to: "/trips" },
    { label: "On the road", value: running.length, icon: "route", detail: "Trips currently in progress", to: "/trips" },
    { label: "Seats reserved", value: reserved, icon: "seat", detail: "Across scheduled and active trips", to: "/trips" },
    { label: "Completed trips", value: trips.filter((trip) => trip.status === "COMPLETED").length, icon: "check", detail: "Your completed assignments", to: "/trips" },
  ] : [
    { label: "Upcoming bookings", value: clientUpcoming.length, icon: "ticket", detail: "Including journeys in progress", to: "/bookings" },
    { label: "Reserved seats", value: activeBookings.reduce((total, booking) => total + booking.seatCount, 0), icon: "seat", detail: "Your active reservations", to: "/bookings" },
    { label: "Active packages", value: data?.packages.filter((item) => ["PENDING", "APPROVED"].includes(item.status)).length || 0, icon: "package", detail: "Pending or approved requests", to: "/packages" },
    { label: "Unread updates", value: unread, icon: "bell", detail: "Journey and reservation updates", to: "/notifications" },
  ];
  const shortcuts: { to: string; label: string; icon: IconName }[] = role === "ADMIN" ? [
    { to: "/trips/new", label: "Plan a trip", icon: "plus" },
    { to: "/people", label: "Manage users", icon: "users" },
  ] : role === "DRIVER" ? [
    { to: "/trips", label: "My assignments", icon: "route" },
    { to: "/profile", label: "My profile", icon: "user" },
  ] : [
    { to: "/trips", label: "Find a journey", icon: "search" },
    { to: "/packages", label: "Send a package", icon: "package" },
  ];

  return (
    <div className="page-stack dashboard-page">
      <PageHeading title={role === "ADMIN" ? "Operations overview" : "Your dashboard"}
        description={`Welcome back${user?.firstName ? `, ${user.firstName}` : ""}. ${role === "ADMIN" ? "Here’s what’s happening across your transport operations." : role === "DRIVER" ? "Your assignments, departures, and updates in one place." : "Keep track of your journeys, reservations, and packages."}`}
        actions={<>
          <button className="btn secondary" onClick={resource.refresh} disabled={resource.loading} aria-label="Refresh dashboard">
            <Icon name="refresh" size={16} /><span>{resource.loading && data ? "Refreshing…" : "Refresh"}</span>
          </button>
          <Link className="btn primary" to={role === "ADMIN" ? "/trips/new" : "/trips"}>
            <Icon name={role === "ADMIN" ? "plus" : "route"} size={18} />{role === "ADMIN" ? "Create trip" : role === "DRIVER" ? "My trips" : "Find a trip"}
          </Link>
        </>} />
      {resource.loading && !data ? <Loading label="Loading your workspace…" /> : resource.error
        ? <ErrorState message={resource.error} retry={resource.refresh} /> : data && <>
          <div className="dashboard-meta"><span className="workspace-kicker">{role === "ADMIN" ? "Operations at a glance" : "At a glance"}</span>
            <span>Updated {time(data.updatedAt)}</span></div>
          <div className="stats-grid dashboard-stats">
            {metrics.map((metric) => <Link key={metric.label} to={metric.to} className="metric-link">
              <StatCard label={metric.label} value={metric.value} icon={metric.icon} detail={metric.detail} />
            </Link>)}
          </div>
          <div className="dashboard-grid">
            <section className="panel departure-panel">
              <div className="section-heading">
                <div><h2>{role === "CLIENT" ? "Your journeys" : "Departure board"}</h2><p className="section-caption">{role === "CLIENT" ? "Keep your next journey within reach" : "Schedules and passenger availability"}</p></div>
                <Link className="text-link" to={role === "CLIENT" && filter !== "available" ? "/bookings" : "/trips"}>View all <Icon name="arrow" size={15} /></Link>
              </div>
              <div className="board-toolbar">
                <div className="filter-tabs" aria-label="Filter dashboard journeys">
                  {(role === "CLIENT" ? [["upcoming", "My bookings"], ["available", "Find a trip"]] : [["upcoming", "Upcoming"], ["week", "Next 7 days"], ["running", "On the road"]]).map(([value, label]) =>
                    <button key={value} className={filter === value ? "active" : ""} aria-pressed={filter === value} onClick={() => setFilter(value as BoardFilter)}>{label}</button>)}
                </div>
                <span className="board-count">{boardRows.length} {boardRows.length === 1 ? "journey" : "journeys"}</span>
              </div>
              {boardRows.length ? <div className="departure-list">
                {boardRows.slice(0, 5).map((row) => <Link key={row.key} to={row.to} className="departure-row">
                  <span className="departure-date"><strong>{row.trip.departureDateTime ? date(row.trip.departureDateTime, { day: "2-digit" }) : "—"}</strong><small>{row.trip.departureDateTime ? date(row.trip.departureDateTime, { month: "short" }) : "TBC"}</small></span>
                  <div className="departure-route"><strong>{origin(row.trip)}<Icon name="arrow" size={15} />{destination(row.trip)}</strong>
                    <span><Icon name="clock" size={13} />{dateTime(row.trip.departureDateTime)}<span className="route-stop-count"> · {row.trip.stops.length} stops</span></span>
                  </div>
                  <div className="departure-capacity"><strong>{row.seats}</strong><span>{row.reserved ? "seats reserved" : "seats available"}</span></div>
                  <StatusBadge status={row.trip.status} /><Icon name="chevron" size={17} />
                </Link>)}
              </div> : <EmptyState title={role === "CLIENT" && filter !== "available" ? "Your next journey starts here" : filter === "running" ? "No trips on the road" : filter === "week" ? "No departures in the next 7 days" : "No scheduled departures"}
                description={role === "ADMIN" ? "Plan a route, assign your resources, and publish it when everything is ready." : role === "DRIVER" ? "Assigned journeys will appear here as they are scheduled." : "Browse available routes and reserve a seat for your next trip."}
                action={<Link className="btn secondary small" to={role === "ADMIN" ? "/trips/new" : "/trips"}>{role === "ADMIN" ? "Plan your next trip" : "Browse trips"}<Icon name="arrow" size={15} /></Link>} />}
              <div className="panel-footnote"><Icon name="info" size={14} /><span>Times are displayed in your local time zone.{boardRows.length > 5 ? " Showing the next 5 journeys." : ""}</span></div>
            </section>
            <section className="panel attention-panel">
              <div className="section-heading"><div><h2>Needs attention</h2><p className="section-caption">Your next steps, in one place</p></div>
                <span className={`attention-total${attention.length ? " has-items" : ""}`}>{attention.reduce((sum, item) => sum + item.count, 0)}</span></div>
              {attention.length ? <div className="attention-list">{attention.map((item) => <Link key={item.label} to={item.to} className="attention-row">
                <span className="attention-icon"><Icon name={item.icon} size={18} /></span><span><strong>{item.label}</strong><small>{item.detail}</small></span><b>{item.count}</b><Icon name="chevron" size={14} />
              </Link>)}</div> : <div className="attention-clear"><span><Icon name="check" size={23} /></span><h3>You’re up to date</h3><p>No outstanding items in this queue.</p></div>}
              <div className="dashboard-shortcuts"><h3>Quick access</h3>{shortcuts.map((item) => <Link key={item.to} to={item.to}><Icon name={item.icon} size={17} />{item.label}<Icon name="arrow" size={15} /></Link>)}</div>
            </section>
          </div>
          <div className="dashboard-lower-grid">
            <section className="panel snapshot-panel">
              <div className="section-heading"><div><h2>{role === "CLIENT" ? "Reservation summary" : "Operations snapshot"}</h2><p className="section-caption">{role === "CLIENT" ? "A clear view of your booking history" : "Trip status and passenger capacity"}</p></div><Icon name="overview" size={19} /></div>
              {role === "CLIENT" ? <div className="reservation-totals"><div><strong>{bookings.filter((booking) => booking.status === "CONFIRMED").length}</strong><span>Confirmed bookings</span></div><div><strong>{bookings.filter((booking) => booking.status === "CANCELLED").length}</strong><span>Cancelled bookings</span></div></div> : <>
                <div className="status-distribution">{tripStatuses.map((status) => {
                  const count = trips.filter((trip) => trip.status === status).length;
                  return <div key={status} className="distribution-row"><StatusBadge status={status} /><div className="distribution-track" aria-hidden="true"><span className={`distribution-fill fill-${status.toLowerCase()}`} style={{ width: `${trips.length ? count / trips.length * 100 : 0}%` }} /></div><strong>{count}</strong></div>;
                })}</div>
                <div className="occupancy-summary"><div><span>Passenger seats reserved</span><strong>{capacity ? `${reserved} / ${capacity}` : "No scheduled capacity"}</strong></div>
                  <div className="capacity-meter" role="meter" aria-label="Passenger seats reserved across scheduled and active trips" aria-valuemin={0} aria-valuemax={100} aria-valuenow={occupancy} aria-valuetext={capacity ? `${reserved} of ${capacity} seats reserved` : "No scheduled capacity"}><span style={{ width: `${occupancy}%` }} /></div>
                  <small>Across upcoming departures and trips on the road</small>
                </div>
              </>}
            </section>
            <section className="panel updates-panel">
              <div className="section-heading"><div><h2>Latest updates</h2><p className="section-caption">Recent notifications for your account</p></div><Link className="text-link" to="/notifications">Inbox<Icon name="arrow" size={15} /></Link></div>
              {latest.length ? <div className="dashboard-updates">{latest.map((notice) => <Link key={notice.id} to="/notifications" className="update-row"><span className={`update-marker${notice.read ? "" : " unread"}`} /><div><strong>{notice.title.replaceAll("_", " ").toLowerCase()}</strong><p>{notice.message}</p><small>{dateTime(notice.createdAt)}{notice.read ? "" : " · Unread"}</small></div></Link>)}</div>
                : <div className="updates-empty"><span className="empty-icon"><Icon name="bell" size={23} /></span><h3>No updates yet</h3><p>Trip and reservation updates will appear here.</p></div>}
            </section>
          </div>
        </>}
    </div>
  );
}
