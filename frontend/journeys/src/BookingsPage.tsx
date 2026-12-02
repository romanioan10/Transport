import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { Link } from "react-router-dom";
import { bookingApi } from "../../shared/src/support/api/endpoints";
import { useAuth } from "../../shared/src/support/context/auth";
import { useToast } from "../../shared/src/support/context/toast";
import { useResource } from "../../shared/src/support/hooks/useResource";
import { useNow } from "../../shared/src/support/hooks/useNow";
import {
  date,
  dateTime,
  errorMessage,
  fullName,
  initials,
  money,
  routeName,
} from "../../shared/src/support/lib/format";
import {
  Alert,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Loading,
  Modal,
  PageHeading,
  RouteTimeline,
  SearchField,
  StatusBadge,
} from "../../shared/src/support/components/ui";
import Icon from "../../shared/src/support/components/Icon";
import type { BookingDto, PaymentStatus } from "../../shared/src/support/types";

export default function BookingsPage() {
  const { user } = useAuth();
  const admin = user?.role === "ADMIN";
  const now = useNow();
  const loader = useCallback(
    () => (admin ? bookingApi.list() : bookingApi.mine()),
    [admin],
  );
  const resource = useResource(loader);
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState("ALL");
  const [payment, setPayment] = useState<BookingDto | null>(null);
  const [details, setDetails] = useState<BookingDto | null>(null);
  const [cancel, setCancel] = useState<BookingDto | null>(null);
  const [pending, setPending] = useState(false);
  const toast = useToast();
  const filtered = (resource.data || []).filter(
    (booking) =>
      (filter === "ALL" || booking.status === filter) &&
      `${routeName(booking.trip)} ${fullName(booking.client)} ${booking.client.email}`
        .toLowerCase()
        .includes(search.toLowerCase()),
  );
  const canCancel = (booking: BookingDto) =>
    booking.status === "CONFIRMED" &&
    booking.trip.status !== "COMPLETED" &&
    booking.trip.status !== "CANCELLED" &&
    (admin ||
      (booking.trip.status === "PLANNED" &&
        !!booking.trip.departureDateTime &&
        Date.parse(booking.trip.departureDateTime) > now));
  async function cancelBooking() {
    if (!cancel) return;
    setPending(true);
    try {
      await bookingApi.cancel(cancel.id);
      toast("Booking cancelled. The seats are available again.");
      setCancel(null);
      resource.refresh();
    } catch (error) {
      toast(errorMessage(error), "error");
    } finally {
      setPending(false);
    }
  }
  return (
    <div className="page-stack">
      <PageHeading
        eyebrow={
          admin
            ? "EVERY PASSENGER, TAKEN CARE OF"
            : "GOOD THINGS ON YOUR CALENDAR"
        }
        title={admin ? "Passenger bookings" : "My bookings"}
        description={
          admin
            ? "Manage reservations and manual payment records."
            : "View your reservations and cancellation options."
        }
        actions={
          !admin ? (
            <Link className="btn primary" to="/trips">
              Find a trip
              <Icon name="arrow" size={17} />
            </Link>
          ) : undefined
        }
      />
      <div className="filter-panel">
        <SearchField
          value={search}
          onChange={setSearch}
          placeholder={
            admin
              ? "Search a passenger, city, or route…"
              : "Search your journeys…"
          }
        />
        <div className="filter-tabs compact" aria-label="Filter bookings">
          {[
            ["ALL", "All bookings"],
            ["CONFIRMED", "Confirmed"],
            ["CANCELLED", "Cancelled"],
          ].map(([value, label]) => (
            <button
              key={value}
              className={filter === value ? "active" : ""}
              aria-pressed={filter === value}
              onClick={() => setFilter(value)}
            >
              {label}
            </button>
          ))}
        </div>
      </div>
      {resource.loading ? (
        <Loading label="Loading bookings..." />
      ) : resource.error ? (
        <ErrorState message={resource.error} retry={resource.refresh} />
      ) : filtered.length ? (
        admin ? (
          <section className="panel table-panel">
            <div className="section-heading">
              <h2>
                All reservations{" "}
                <span className="count-pill">{filtered.length}</span>
              </h2>
              <span className="muted">
                Prices and payments are recorded manually
              </span>
            </div>
            <div className="table-scroll">
              <table>
                <thead>
                  <tr>
                    <th>Passenger</th>
                    <th>Journey</th>
                    <th>Seats</th>
                    <th>Status</th>
                    <th>Total fare</th>
                    <th>Actions</th>
                  </tr>
                </thead>
                <tbody>
                  {filtered.map((booking) => (
                    <tr key={booking.id}>
                      <td>
                        <div className="person-cell">
                          <span className="avatar small-avatar">
                            {initials(booking.client)}
                          </span>
                          <span>
                            <strong>{fullName(booking.client)}</strong>
                            <small>{booking.client.email}</small>
                          </span>
                        </div>
                      </td>
                      <td>
                        <button
                          className="table-link"
                          onClick={() => setDetails(booking)}
                        >
                          {routeName(booking.trip)}
                        </button>
                        <small>
                          {dateTime(booking.trip.departureDateTime)}
                        </small>
                      </td>
                      <td>{booking.seatCount}</td>
                      <td>
                        <StatusBadge status={booking.status} />
                      </td>
                      <td>
                        <strong>
                          {booking.priceAmount === null
                            ? "Not priced yet"
                            : money(booking.priceAmount, booking.currency)}
                        </strong>
                        {booking.priceAmount !== null && (
                          <small>
                            <StatusBadge status={booking.paymentStatus} />
                          </small>
                        )}
                      </td>
                      <td>
                        <div className="cell-actions">
                          <button
                            className="btn secondary small"
                            onClick={() => setPayment(booking)}
                          >
                            <Icon name="payment" size={15} />
                            Payment
                          </button>
                          {canCancel(booking) && (
                            <button
                              className="icon-button danger-text"
                              aria-label={`Cancel booking for ${fullName(booking.client)}`}
                              onClick={() => setCancel(booking)}
                            >
                              <Icon name="x" size={17} />
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </section>
        ) : (
          <div className="booking-grid">
            {filtered.map((booking) => (
              <article key={booking.id} className="booking-card">
                <div className="booking-card-heading">
                  <StatusBadge status={booking.status} />
                </div>
                <span className="eyebrow">
                  {date(booking.trip.departureDateTime, {
                    weekday: "long",
                    day: "numeric",
                    month: "long",
                  })}
                </span>
                <h2>{routeName(booking.trip)}</h2>
                <div className="booking-summary">
                  <span>
                    <Icon name="clock" size={16} />
                    {dateTime(booking.trip.departureDateTime)}
                  </span>
                  <span>
                    <Icon name="users" size={16} />
                    {booking.seatCount}{" "}
                    {booking.seatCount === 1 ? "passenger" : "passengers"}
                  </span>
                </div>
                <div className="booking-fare">
                  <span>Total fare</span>
                  <strong>
                    {money(booking.priceAmount, booking.currency)}
                  </strong>
                  {booking.priceAmount !== null && (
                    <StatusBadge status={booking.paymentStatus} />
                  )}
                </div>
                <div className="booking-card-actions">
                  <button
                    className="btn secondary"
                    onClick={() => setDetails(booking)}
                  >
                    Journey details
                    <Icon name="arrow" size={16} />
                  </button>
                  {canCancel(booking) && (
                    <button
                      className="btn ghost small danger-text"
                      onClick={() => setCancel(booking)}
                    >
                      Cancel booking
                    </button>
                  )}
                </div>
              </article>
            ))}
          </div>
        )
      ) : (
        <section className="panel">
          <EmptyState
            icon="ticket"
            title={
              resource.data?.length
                ? "No matching reservations"
                : admin
                  ? "No bookings yet"
                  : "No bookings yet"
            }
            description={
              resource.data?.length
                ? "Try another search or booking status."
                : admin
                  ? "Confirmed bookings will appear here when passengers reserve their seats."
                  : "Browse trips to make a reservation."
            }
            action={
              !admin ? (
                <Link className="btn primary" to="/trips">
                  Explore available trips
                  <Icon name="arrow" size={17} />
                </Link>
              ) : undefined
            }
          />
        </section>
      )}
      {cancel && (
        <ConfirmDialog
          title="Cancel this reservation?"
          description={`This cancels ${cancel.seatCount} ${cancel.seatCount === 1 ? "seat" : "seats"} on ${routeName(cancel.trip)} and releases the space for other passengers. A cancelled booking cannot be restored.`}
          label="Cancel booking"
          onClose={() => setCancel(null)}
          onConfirm={() => void cancelBooking()}
          busy={pending}
        />
      )}
      {payment && (
        <PaymentModal
          booking={payment}
          onClose={() => setPayment(null)}
          onSaved={() => {
            setPayment(null);
            resource.refresh();
          }}
        />
      )}
      {details && (
        <Modal
          title={routeName(details.trip)}
          description={`Booking ${details.id.slice(0, 8).toUpperCase()} · ${details.seatCount} ${details.seatCount === 1 ? "passenger" : "passengers"}`}
          onClose={() => setDetails(null)}
          wide
        >
          <div className="booking-detail-status">
            <StatusBadge status={details.status} />
            <span>{dateTime(details.trip.departureDateTime)}</span>
          </div>
          <RouteTimeline trip={details.trip} />
          <div className="booking-stop-summary">
            <div>
              <small>Your pickup</small>
              <strong>
                {
                  details.trip.stops.find(
                    (stop) => stop.id === details.pickupStopId,
                  )?.location.city
                }
              </strong>
            </div>
            <Icon name="arrow" />
            <div>
              <small>Your drop-off</small>
              <strong>
                {
                  details.trip.stops.find(
                    (stop) => stop.id === details.dropOffStopId,
                  )?.location.city
                }
              </strong>
            </div>
          </div>
          {details.driver && (
            <div className="contact-card">
              <span className="round-icon">
                <Icon name="user" />
              </span>
              <div>
                <small>Your driver</small>
                <strong>{fullName(details.driver)}</strong>
                {details.driver.phoneNumber && (
                  <a href={`tel:${details.driver.phoneNumber}`}>
                    {details.driver.phoneNumber}
                  </a>
                )}
              </div>
            </div>
          )}
          {admin && (
            <div className="contact-card">
              <span className="round-icon peach">
                <Icon name="users" />
              </span>
              <div>
                <small>Booking contact</small>
                <strong>{fullName(details.client)}</strong>
                <span>{details.client.email}</span>
                {details.client.phoneNumber && (
                  <a href={`tel:${details.client.phoneNumber}`}>
                    {details.client.phoneNumber}
                  </a>
                )}
              </div>
            </div>
          )}
          {details.notes && <p className="info-note">{details.notes}</p>}
          <div className="modal-actions">
            <button className="btn primary" onClick={() => setDetails(null)}>
              Close
              <Icon name="check" size={16} />
            </button>
          </div>
        </Modal>
      )}
    </div>
  );
}

function PaymentModal({
  booking,
  onClose,
  onSaved,
}: {
  booking: BookingDto;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [amount, setAmount] = useState(booking.priceAmount?.toString() || "");
  const [currency, setCurrency] = useState(booking.currency);
  const [paymentStatus, setPaymentStatus] = useState<PaymentStatus>(
    booking.paymentStatus,
  );
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const toast = useToast();
  async function submit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      await bookingApi.payment(booking.id, {
        priceAmount: Number(amount),
        currency,
        paymentStatus,
      });
      toast("Fare and payment details updated.");
      onSaved();
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  return (
    <Modal
      title="Fare & payment"
      description={`${fullName(booking.client)} · ${booking.seatCount} ${booking.seatCount === 1 ? "seat" : "seats"}`}
      onClose={onClose}
      busy={pending}
    >
      <form className="form" onSubmit={submit}>
        <div className="form-row">
          <label>
            Total booking fare
            <input
              required
              type="number"
              min={0}
              max={9999999999.99}
              step="0.01"
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              placeholder="0.00"
            />
          </label>
          <label>
            Currency
            <input
              required
              maxLength={3}
              pattern="[A-Z]{3}"
              value={currency}
              onChange={(event) =>
                setCurrency(event.target.value.toUpperCase())
              }
              placeholder="EUR"
            />
          </label>
        </div>
        <label>
          Payment status
          <select
            value={paymentStatus}
            onChange={(event) =>
              setPaymentStatus(event.target.value as PaymentStatus)
            }
          >
            <option value="UNPAID">Unpaid</option>
            <option value="PAID">Paid</option>
          </select>
        </label>
        <p className="field-hint">
          Record the total fare for the whole booking. This does not charge the
          passenger.
        </p>
        {error && <Alert>{error}</Alert>}
        <div className="modal-actions">
          <button
            className="btn secondary"
            type="button"
            disabled={pending}
            onClick={onClose}
          >
            Cancel
          </button>
          <button className="btn primary" disabled={pending}>
            {pending ? "Saving…" : "Save payment details"}
          </button>
        </div>
      </form>
    </Modal>
  );
}
