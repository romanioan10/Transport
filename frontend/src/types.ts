export type UserRole = "ADMIN" | "DRIVER" | "CLIENT";
export type UserStatus = "ACTIVE" | "DISABLED";

export interface UserDto {
  id: number;
  email: string;
  firstName: string;
  lastName: string;
  phoneNumber: string | null;
  role: UserRole;
  status: UserStatus;
  createdAt: string | null;
}

export interface VehicleDto {
  status: "ACTIVE" | "INACTIVE" | "MAINTENANCE";
  id: number;
  licensePlate: string;
  model: string;
  capacityVolume: number;
  capacityWeight: number;
  active: boolean;
  driver: UserDto | null;
  passengerCapacity: number;
}

export interface DriverDto {
  userDto: UserDto;
  vehicle: VehicleDto | null;
}

export interface AuthResponse {
  token: string;
}

export interface RegisterPayload {
  email: string;
  password: string;
  firstName: string;
  lastName: string;
  phoneNumber: string | null;
}

export interface NewVehiclePayload {
  licensePlate: string;
  model: string;
  capacityVolume: number;
  capacityWeight: number;
  passengerCapacity?: number;
}

export interface UpdateVehiclePayload {
  licensePlate: string;
  model: string;
  capacityVolume: number;
  capacityWeight: number;
  active: boolean;
  passengerCapacity?: number;
}

export interface UpdateUserProfilePayload {
  firstName: string;
  lastName: string;
  phoneNumber: string | null;
}

export interface NewUserPayload {
  email: string;
  password: string;
  firstName: string;
  lastName: string;
  phoneNumber: string | null;
  role: UserRole;
  status?: UserStatus;
}

export interface UserFilters {
  role?: UserRole;
  status?: UserStatus;
  q?: string;
}

export interface VehicleFilters {
  active?: boolean;
  plate?: string;
  model?: string;
}

export interface AssignmentDto {
  id: number;
  driver: UserDto;
  vehicle: VehicleDto;
  active: boolean;
  assignedAt: string | null;
  unassignedAt: string | null;
}

export type TripStatus =
  | "DRAFT"
  | "PLANNED"
  | "IN_PROGRESS"
  | "COMPLETED"
  | "CANCELLED";
export type BookingStatus = "CONFIRMED" | "CANCELLED";
export type PaymentStatus = "UNPAID" | "PAID";
export interface LocationDto {
  country: string;
  city: string;
  addressLine: string;
  label?: string | null;
  latitude?: number | null;
  longitude?: number | null;
}
export interface TripStopDto {
  id: string;
  stopOrder: number;
  type: "ORIGIN" | "INTERMEDIATE" | "DESTINATION";
  location: LocationDto;
}
export interface TripDto {
  id: string;
  status: TripStatus;
  departureDateTime: string | null;
  estimatedArrivalDateTime: string | null;
  passengerCapacity: number | null;
  remainingSeats: number;
  cargoVolumeCapacity: number | null;
  cargoWeightCapacity: number | null;
  stops: TripStopDto[];
  createdAt: string;
  updatedAt: string;
}
export interface TripDetailsDto {
  trailerId: string | null;
  remainingCargoVolumeCm3: number;
  remainingCargoWeightKg: number;
  trip: TripDto;
  driverId: number | null;
  vehicleId: number | null;
  driver: UserDto | null;
}
export interface TripPayload {
  trailerId?: string | null;
  departureDateTime: string | null;
  estimatedArrivalDateTime: string | null;
  driverId: number | null;
  vehicleId: number | null;
  stops: Omit<TripStopDto, "id">[];
}
export interface BookingDto {
  id: string;
  trip: TripDto;
  client: UserDto;
  pickupStopId: string;
  dropOffStopId: string;
  seatCount: number;
  status: BookingStatus;
  notes: string | null;
  priceAmount: number | null;
  currency: string;
  paymentStatus: PaymentStatus;
  driver: {
    firstName: string;
    lastName: string;
    phoneNumber: string | null;
  } | null;
  createdAt: string;
  updatedAt: string;
}
export interface BookingPayload {
  tripId: string;
  pickupStopId: string;
  dropOffStopId: string;
  seatCount: number;
  notes: string;
}
export interface PaymentPayload {
  priceAmount: number;
  currency: string;
  paymentStatus: PaymentStatus;
}
