import type { ReactNode } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { useAuth } from "../context/auth";
import type { UserRole } from "../types";
import { ErrorState, Loading } from "./ui";

export default function ProtectedRoute({ children, allowedRoles }: {
  children: ReactNode;
  allowedRoles?: UserRole[];
}) {
  const { user, status, error, refresh } = useAuth();
  const location = useLocation();
  if (status === "loading") return <Loading />;
  if (status === "error") return <ErrorState message={error} retry={refresh} />;
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  if (allowedRoles && !allowedRoles.includes(user.role)) return <Navigate to="/dashboard" replace />;
  return <>{children}</>;
}
