import { useEffect, useId, useRef } from "react";
import type { ReactNode } from "react";
import { Link } from "react-router-dom";
import Icon from "./Icon";
import type { IconName } from "./Icon";
import type { TripDto } from "../types";
import { date, destination, duration, origin, time } from "../lib/format";

export function Brand() {
  return (
    <Link to="/" className="brand" aria-label="Transport home">
      <span className="brand-mark">
        <Icon name="truck" size={22} />
      </span>
      <span className="brand-wordmark">
        Transport<small>MANAGEMENT PLATFORM</small>
      </span>
    </Link>
  );
}

export function PageHeading({
  title,
  description,
  actions,
}: {
  eyebrow?: string;
  title: string;
  description?: string;
  actions?: ReactNode;
}) {
  return (
    <div className="page-heading">
      <div>
        <h1>{title}</h1>
        {description && <p className="page-description">{description}</p>}
      </div>
      {actions && <div className="actions">{actions}</div>}
    </div>
  );
}

export function StatusBadge({ status }: { status: string }) {
  const labels: Record<string, string> = {
    DRAFT: "Draft",
    PLANNED: "Scheduled",
    IN_PROGRESS: "On the road",
    COMPLETED: "Completed",
    CANCELLED: "Cancelled",
    CONFIRMED: "Confirmed",
    ACTIVE: "Active",
    DISABLED: "Disabled",
    INACTIVE: "Inactive",
    PAID: "Paid",
    UNPAID: "Unpaid",
    ADMIN: "Admin",
    DRIVER: "Driver",
    CLIENT: "Client",
    PENDING: "Pending",
    APPROVED: "Approved",
    REJECTED: "Rejected",
    MAINTENANCE: "Maintenance",
  };
  return (
    <span className={`status-badge status-${status.toLowerCase()}`}>
      <span className="status-dot" />
      {labels[status] || status}
    </span>
  );
}
export function Alert({ children }: { children: ReactNode }) {
  return (
    <div className="form-alert" role="alert">
      <Icon name="info" />
      <span>{children}</span>
    </div>
  );
}
export function Loading({ label = "Loading..." }: { label?: string }) {
  return (
    <div className="loading-state" role="status">
      <span className="spinner" />
      <span>{label}</span>
    </div>
  );
}
export function ErrorState({
  message,
  retry,
}: {
  message: string;
  retry: () => void;
}) {
  return (
    <div className="empty-state error-state" role="alert">
      <span className="empty-icon peach">
        <Icon name="info" size={30} />
      </span>
      <h2>Unable to load data</h2>
      <p>{message}</p>
      <button className="btn secondary" onClick={retry}>
        <Icon name="refresh" />
        Try again
      </button>
    </div>
  );
}
export function EmptyState({
  title,
  description,
  icon = "route",
  action,
}: {
  title: string;
  description: string;
  icon?: IconName;
  action?: ReactNode;
}) {
  return (
    <div className="empty-state">
      <span className="empty-icon">
        <Icon name={icon} size={30} />
      </span>
      <h2>{title}</h2>
      <p>{description}</p>
      {action}
    </div>
  );
}
export function SearchField({
  value,
  onChange,
  placeholder = "Search…",
}: {
  value: string;
  onChange: (value: string) => void;
  placeholder?: string;
}) {
  return (
    <label className="search-field">
      <Icon name="search" />
      <span className="sr-only">{placeholder}</span>
      <input
        type="search"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        placeholder={placeholder}
      />
    </label>
  );
}
export function StatCard({
  label,
  value,
  icon,
  detail,
}: {
  label: string;
  value: ReactNode;
  icon: IconName;
  detail: string;
}) {
  return (
    <div
      className={
        "stat-card stat-" +
        (icon === "ticket"
          ? "teal"
          : icon === "truck" || icon === "calendar"
            ? "slate"
            : "blue")
      }
    >
      <div className="stat-top">
        <span>{label}</span>
        <span className="stat-icon">
          <Icon name={icon} size={20} />
        </span>
      </div>
      <strong>{value}</strong>
      <span className="stat-detail">{detail}</span>
    </div>
  );
}

export function Modal({
  title,
  description,
  children,
  onClose,
  busy = false,
  wide = false,
}: {
  title: string;
  description?: string;
  children: ReactNode;
  onClose: () => void;
  busy?: boolean;
  wide?: boolean;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  const id = useId();
  useEffect(() => {
    const dialog = ref.current;
    const previous = document.activeElement as HTMLElement | null;
    dialog?.showModal();
    dialog?.querySelector<HTMLElement>("input, select, textarea")?.focus();
    return () => {
      dialog?.close();
      previous?.focus();
    };
  }, []);
  return (
    <dialog
      ref={ref}
      className={`modal ${wide ? "modal-wide" : ""}`}
      aria-labelledby={id}
      onCancel={(event) => {
        event.preventDefault();
        if (!busy) onClose();
      }}
    >
      <div className="modal-heading">
        <div>
          <h2 id={id}>{title}</h2>
          {description && <p>{description}</p>}
        </div>
        <button
          type="button"
          className="icon-button"
          aria-label="Close dialog"
          onClick={onClose}
          disabled={busy}
        >
          <Icon name="x" />
        </button>
      </div>
      {children}
    </dialog>
  );
}
export function ConfirmDialog({
  title,
  description,
  onClose,
  onConfirm,
  busy,
  label = "Confirm",
  destructive = true,
}: {
  title: string;
  description: string;
  onClose: () => void;
  onConfirm: () => void;
  busy: boolean;
  label?: string;
  destructive?: boolean;
}) {
  return (
    <Modal title={title} onClose={onClose} busy={busy}>
      <div className="confirmation-icon">
        <Icon name="info" size={28} />
      </div>
      <p className="confirm-copy">{description}</p>
      <div className="modal-actions">
        <button className="btn secondary" disabled={busy} onClick={onClose}>
          Cancel
        </button>
        <button
          className={destructive ? "btn danger" : "btn primary"}
          disabled={busy}
          onClick={onConfirm}
        >
          {busy ? "Please wait…" : label}
        </button>
      </div>
    </Modal>
  );
}
export function TripCard({
  trip,
  footer,
}: {
  trip: TripDto;
  footer?: ReactNode;
}) {
  return (
    <article className="trip-card">
      <div className="trip-main">
        <span className="trip-route-icon">
          <Icon name="route" size={22} />
        </span>
        <div className="trip-summary">
          <h3>
            <Link to={"/trips/" + trip.id}>
              {origin(trip)} &rarr; {destination(trip)}
            </Link>
          </h3>
          <p className="trip-meta">
            <span>
              <Icon name="calendar" size={14} />
              {date(trip.departureDateTime)}
            </span>
            <span>
              <Icon name="clock" size={14} />
              {time(trip.departureDateTime)}
            </span>
            <span>{duration(trip)}</span>
          </p>
        </div>
      </div>
      <div className="trip-card-status">
        <StatusBadge status={trip.status} />
        <span className="seat-count">
          <Icon name="seat" size={14} />
          {trip.status === "DRAFT"
            ? (trip.passengerCapacity ?? 0) + " passenger seats"
            : trip.remainingSeats + " seats available"}
        </span>
      </div>
      {footer || (
        <Link to={"/trips/" + trip.id} className="btn secondary small">
          View trip
        </Link>
      )}
    </article>
  );
}

export function RouteTimeline({ trip }: { trip: TripDto }) {
  return (
    <ol className="route-timeline">
      {trip.stops.map((stop, index) => (
        <li key={stop.id}>
          <span
            className={`timeline-dot ${index === 0 || index === trip.stops.length - 1 ? "endpoint" : ""}`}
          />
          <div>
            <span className="eyebrow">
              {stop.type === "ORIGIN"
                ? "Departure"
                : stop.type === "DESTINATION"
                  ? "Arrival"
                  : `Stop ${index}`}
            </span>
            <h3>
              {stop.location.city}, {stop.location.country}
            </h3>
            <p>
              {stop.location.addressLine}
              {stop.location.label ? ` · ${stop.location.label}` : ""}
            </p>
          </div>
          {(index === 0 || index === trip.stops.length - 1) && (
            <strong className="timeline-time">
              {time(
                index === 0
                  ? trip.departureDateTime
                  : trip.estimatedArrivalDateTime,
              )}
            </strong>
          )}
        </li>
      ))}
    </ol>
  );
}
