import { apiFetch } from "./client";
import type {
  AssignmentDto,
  AuthResponse,
  DriverDto,
  NewUserPayload,
  NewVehiclePayload,
  RegisterPayload,
  UpdateUserProfilePayload,
  UpdateVehiclePayload,
  UserDto,
  UserFilters,
  UserRole,
  UserStatus,
  VehicleDto,
  VehicleFilters,
  TripDto,
  TripDetailsDto,
  TripPayload,
  TripStatus,
  BookingDto,
  BookingPayload,
  PaymentPayload,
} from "../types";

function buildQuery(params: Record<string, unknown>): string {
  const parts = Object.entries(params)
    .filter(([, v]) => v !== undefined && v !== "" && v !== null)
    .map(
      ([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`,
    );
  return parts.length ? `?${parts.join("&")}` : "";
}

export const authApi = {
  login: (email: string, password: string) =>
    apiFetch<AuthResponse>("/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password }),
    }),
  register: (data: RegisterPayload) =>
    apiFetch<AuthResponse>("/auth/register", {
      method: "POST",
      body: JSON.stringify(data),
    }),
};

export const userApi = {
  me: () => apiFetch<UserDto>("/users/me"),
  updateMe: (data: UpdateUserProfilePayload) =>
    apiFetch<UserDto>("/users/me", {
      method: "PUT",
      body: JSON.stringify(data),
    }),
  list: (filters: UserFilters = {}) =>
    apiFetch<UserDto[]>(`/users${buildQuery({ ...filters })}`),
  drivers: () => apiFetch<UserDto[]>("/users/drivers"),
  clients: () => apiFetch<UserDto[]>("/users/clients"),
  getById: (id: number) => apiFetch<UserDto>(`/users/${id}`),
  create: (data: NewUserPayload) =>
    apiFetch<UserDto>("/users", {
      method: "POST",
      body: JSON.stringify(data),
    }),
  updateProfile: (id: number, data: UpdateUserProfilePayload) =>
    apiFetch<UserDto>(`/users/${id}`, {
      method: "PUT",
      body: JSON.stringify(data),
    }),
  updateRole: (id: number, role: UserRole) =>
    apiFetch<UserDto>(`/users/${id}/role`, {
      method: "PUT",
      body: JSON.stringify({ role }),
    }),
  updateStatus: (id: number, status: UserStatus) =>
    apiFetch<UserDto>(`/users/${id}/status`, {
      method: "PUT",
      body: JSON.stringify({ status }),
    }),
  remove: (id: number) =>
    apiFetch<void>(`/users/${id}`, {
      method: "DELETE",
    }),
};

export const vehicleApi = {
  operationalStatus: (id:number,status:VehicleDto['status']) => apiFetch<VehicleDto>(`/vehicles/${id}/operational-status?status=${status}`,{method:"PUT"}),
  list: (filters: VehicleFilters = {}) =>
    apiFetch<VehicleDto[]>(`/vehicles${buildQuery({ ...filters })}`),
  getById: (id: number) => apiFetch<VehicleDto>(`/vehicles/${id}`),
  create: (data: NewVehiclePayload) =>
    apiFetch<VehicleDto>("/vehicles", {
      method: "POST",
      body: JSON.stringify(data),
    }),
  update: (id: number, data: UpdateVehiclePayload) =>
    apiFetch<VehicleDto>(`/vehicles/${id}`, {
      method: "PUT",
      body: JSON.stringify(data),
    }),
  updateStatus: (id: number, active: boolean) =>
    apiFetch<VehicleDto>(`/vehicles/${id}/status?active=${active}`, {
      method: "PUT",
    }),
  remove: (id: number) =>
    apiFetch<void>(`/vehicles/${id}`, {
      method: "DELETE",
    }),
};

export const assignmentApi = {
  listActive: () => apiFetch<AssignmentDto[]>("/assignments"),
  listHistory: () => apiFetch<AssignmentDto[]>("/assignments/history"),
  historyForVehicle: (vehicleId: number) =>
    apiFetch<AssignmentDto[]>(`/assignments/history/vehicle/${vehicleId}`),
  historyForDriver: (driverId: number) =>
    apiFetch<AssignmentDto[]>(`/assignments/history/driver/${driverId}`),
  assign: (vehicleId: number, driverId: number) =>
    apiFetch<VehicleDto>("/assignments", {
      method: "POST",
      body: JSON.stringify({ vehicleId, driverId }),
    }),
  unassign: (vehicleId: number) =>
    apiFetch<VehicleDto>(`/assignments/vehicle/${vehicleId}`, {
      method: "DELETE",
    }),
};

export const driverApi = {
  me: () => apiFetch<DriverDto>("/drivers/me"),
};

export const tripApi = {
  available: () => apiFetch<TripDto[]>("/trips/available"),
  availableById: (id: string) => apiFetch<TripDto>(`/trips/available/${id}`),
  list: () => apiFetch<TripDetailsDto[]>("/trips"),
  mine: () => apiFetch<TripDetailsDto[]>("/trips/mine"),
  get: (id: string) => apiFetch<TripDetailsDto>(`/trips/${id}`),
  create: (data: TripPayload) =>
    apiFetch<TripDetailsDto>("/trips", {
      method: "POST",
      body: JSON.stringify(data),
    }),
  update: (id: string, data: TripPayload) =>
    apiFetch<TripDetailsDto>(`/trips/${id}`, {
      method: "PUT",
      body: JSON.stringify(data),
    }),
  status: (id: string, status: TripStatus) =>
    apiFetch<TripDetailsDto>(`/trips/${id}/status`, {
      method: "PUT",
      body: JSON.stringify({ status }),
    }),
};
export const bookingApi = {
  create: (data: BookingPayload) =>
    apiFetch<BookingDto>("/bookings", {
      method: "POST",
      body: JSON.stringify(data),
    }),
  list: () => apiFetch<BookingDto[]>("/bookings"),
  mine: () => apiFetch<BookingDto[]>("/bookings/mine"),
  get: (id: string) => apiFetch<BookingDto>(`/bookings/${id}`),
  forTrip: (id: string) => apiFetch<BookingDto[]>(`/trips/${id}/bookings`),
  cancel: (id: string) =>
    apiFetch<BookingDto>(`/bookings/${id}/cancel`, { method: "POST" }),
  payment: (id: string, data: PaymentPayload) =>
    apiFetch<BookingDto>(`/bookings/${id}/payment`, {
      method: "PUT",
      body: JSON.stringify(data),
    }),
};
