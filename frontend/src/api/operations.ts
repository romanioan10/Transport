import { apiFetch } from './client';
import type { LocationDto, PaymentPayload, UserDto } from '../types';
export interface Trailer { id: string; registrationNumber: string; volumeCapacityCm3: number; weightCapacityKg: number; status: 'ACTIVE'|'INACTIVE'|'MAINTENANCE' }
export interface PackageItem { lengthCm: number; widthCm: number; heightCm: number; weightKg: number; quantity: number; description: string }
export interface Package { id: string; tripId: string; client: UserDto; pickup: LocationDto; delivery: LocationDto; items: PackageItem[]; totalVolumeCm3: number; totalWeightKg: number; status: 'PENDING'|'APPROVED'|'REJECTED'|'CANCELLED'; notes: string|null; priceAmount: number|null; currency: string; paymentStatus: 'UNPAID'|'PAID'; driver: {firstName:string;lastName:string;phoneNumber:string|null}|null }
export interface Notice { id: string; title: string; message: string; read: boolean; createdAt: string; relatedEntityId: string|null }
const write = <T,>(url: string, method: string, data?: unknown) => apiFetch<T>(url,{method, ...(data===undefined?{}:{body:JSON.stringify(data)})});
export const trailerApi = {
 list: () => apiFetch<Trailer[]>('/trailers'),
 save: (data: Omit<Trailer,'id'>, id?: string) => write<Trailer>(id?`/trailers/${id}`:'/trailers',id?'PUT':'POST',data),
 remove: (id:string) => write<void>(`/trailers/${id}`,'DELETE'),
};
export const packageApi = {
 list: () => apiFetch<Package[]>('/package-requests'),
 forTrip: (id:string) => apiFetch<Package[]>(`/package-requests/trip/${id}`),
 create: (data: {tripId:string;pickup:LocationDto;delivery:LocationDto;items:PackageItem[];notes:string}) => write<Package>('/package-requests','POST',data),
 status: (id:string,status:Package['status']) => write<Package>(`/package-requests/${id}/status`,'PUT',{status}),
 payment: (id:string,data:PaymentPayload) => write<Package>(`/package-requests/${id}/payment`,'PUT',data),
};
export const notificationApi = {
 list: () => apiFetch<Notice[]>('/notifications'),
 read: (id:string) => write<Notice>(`/notifications/${id}/read`,'PUT'),
};
export const profileApi = {
 list: () => apiFetch<{userId:number;active:boolean}[]>('/driver-profiles'),
 update: (id:number,active:boolean,temporaryPassword?:string) => write(`/driver-profiles/${id}`,'PUT',{active,temporaryPassword}),
};
