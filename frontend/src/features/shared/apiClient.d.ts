import type { StaffUser } from "../../types/domain";

export interface SharedApiErrorData {
  status: number;
  code: string;
  message: string;
  path?: string;
  traceId?: string;
  details?: Array<{ field: string; issue: string }>;
}

export function apiRequest<T = unknown>(
  path: string,
  options?: RequestInit,
  canRefresh?: boolean
): Promise<T>;

export function getCurrentUser(): Promise<StaffUser>;
export function logout(): Promise<void>;
export function getApiErrorData(error: unknown): SharedApiErrorData | null;
