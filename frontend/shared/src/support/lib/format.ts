import type { TripDto, UserDto } from "../types";

export const fullName = (
  user: Pick<UserDto, "firstName" | "lastName"> | null | undefined,
) => (user ? `${user.firstName} ${user.lastName}`.trim() : "Not assigned");
export const initials = (
  user: Pick<UserDto, "firstName" | "lastName"> | null | undefined,
) =>
  user
    ? `${user.firstName?.[0] || ""}${user.lastName?.[0] || ""}`.toUpperCase()
    : "T";
export function date(
  value: string | null,
  options?: Intl.DateTimeFormatOptions,
) {
  return value
    ? new Intl.DateTimeFormat(
        undefined,
        options || { day: "numeric", month: "short", year: "numeric" },
      ).format(new Date(value))
    : "Date to be confirmed";
}
export const time = (value: string | null) =>
  value ? date(value, { hour: "2-digit", minute: "2-digit" }) : "—";
export const dateTime = (value: string | null) =>
  value
    ? date(value, {
        day: "numeric",
        month: "short",
        hour: "2-digit",
        minute: "2-digit",
      })
    : "To be scheduled";
export function money(value: number | null, currency = "EUR") {
  if (value === null) return "Fare to be confirmed";
  try {
    return new Intl.NumberFormat(undefined, {
      style: "currency",
      currency,
    }).format(value);
  } catch {
    return `${value.toFixed(2)} ${currency}`;
  }
}
export const origin = (trip: TripDto) =>
  trip.stops.find((stop) => stop.type === "ORIGIN")?.location.city ||
  "Choose origin";
export const destination = (trip: TripDto) =>
  trip.stops.find((stop) => stop.type === "DESTINATION")?.location.city ||
  "Choose destination";
export const routeName = (trip: TripDto) =>
  `${origin(trip)} → ${destination(trip)}`;
export const errorMessage = (error: unknown) =>
  error instanceof Error
    ? error.message
    : "Something went wrong. Please try again.";
export function localInput(value: string | null) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000)
    .toISOString()
    .slice(0, 16);
}
export function duration(trip: TripDto) {
  if (!trip.departureDateTime || !trip.estimatedArrivalDateTime)
    return "Schedule to be confirmed";
  const minutes = Math.round(
    (Date.parse(trip.estimatedArrivalDateTime) -
      Date.parse(trip.departureDateTime)) /
      60_000,
  );
  return `${Math.floor(minutes / 60)}h${minutes % 60 ? ` ${minutes % 60}m` : ""} journey`;
}
