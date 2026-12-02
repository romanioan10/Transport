import { Link, Navigate, Route, Routes } from "react-router-dom";
import AuthProvider from "./context/AuthProvider";
import ToastProvider from "./context/ToastProvider";
import { useAuth } from "./context/auth";
import AppLayout from "./components/AppLayout";
import ProtectedRoute from "./components/ProtectedRoute";
import { EmptyState, Loading } from "./components/ui";
import AuthPage from "./pages/AuthPage";
import OverviewPage from "./pages/OverviewPage";
import TripsPage from "./pages/TripsPage";
import TripFormPage from "./pages/TripFormPage";
import TripDetailsPage from "./pages/TripDetailsPage";
import BookingsPage from "./pages/BookingsPage";
import FleetPage from "./pages/FleetPage";
import PeoplePage from "./pages/PeoplePage";
import AssignmentsPage from "./pages/AssignmentsPage";
import ProfilePage from "./pages/ProfilePage";
import TrailersPage from "./pages/TrailersPage";
import PackagesPage from "./pages/PackagesPage";
import NotificationsPage from "./pages/NotificationsPage";
import DriverOperationsPage from "./pages/DriverOperationsPage";

export default function App() {
  return (
    <AuthProvider>
      <ToastProvider>
        <Routes>
          <Route
            path="/login"
            element={<AuthPage key="login" mode="login" />}
          />
          <Route
            path="/register"
            element={<AuthPage key="register" mode="register" />}
          />
          <Route element={<AppLayout />}>
            <Route index element={<Start />} />
            <Route
              path="/dashboard"
              element={
                <ProtectedRoute>
                  <OverviewPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/admin"
              element={<Navigate to="/dashboard" replace />}
            />
            <Route path="/trips" element={<TripsPage />} />
            <Route path="/trailers" element={<ProtectedRoute allowedRoles={["ADMIN"]}><TrailersPage /></ProtectedRoute>} />
            <Route path="/packages" element={<ProtectedRoute><PackagesPage /></ProtectedRoute>} />
            <Route path="/notifications" element={<ProtectedRoute><NotificationsPage /></ProtectedRoute>} />
            <Route path="/driver-operations" element={<ProtectedRoute allowedRoles={["ADMIN"]}><DriverOperationsPage /></ProtectedRoute>} />
            <Route
              path="/trips/new"
              element={
                <ProtectedRoute allowedRoles={["ADMIN"]}>
                  <TripFormPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/trips/:id/edit"
              element={
                <ProtectedRoute allowedRoles={["ADMIN"]}>
                  <TripFormPage />
                </ProtectedRoute>
              }
            />
            <Route path="/trips/:id" element={<TripDetailsPage />} />
            <Route
              path="/bookings"
              element={
                <ProtectedRoute allowedRoles={["ADMIN", "CLIENT"]}>
                  <BookingsPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/fleet"
              element={
                <ProtectedRoute allowedRoles={["ADMIN"]}>
                  <FleetPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/people"
              element={
                <ProtectedRoute allowedRoles={["ADMIN"]}>
                  <PeoplePage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/assignments"
              element={
                <ProtectedRoute allowedRoles={["ADMIN"]}>
                  <AssignmentsPage />
                </ProtectedRoute>
              }
            />
            <Route
              path="/profile"
              element={
                <ProtectedRoute>
                  <ProfilePage />
                </ProtectedRoute>
              }
            />
            <Route
              path="*"
              element={
                <div className="panel">
                  <EmptyState
                    title="A little off route"
                    description="This page has moved or doesn't exist. Let's get you back on your way."
                    action={
                      <Link className="btn primary" to="/">
                        Back to your journey
                      </Link>
                    }
                  />
                </div>
              }
            />
          </Route>
        </Routes>
      </ToastProvider>
    </AuthProvider>
  );
}

function Start() {
  const { user, status } = useAuth();
  if (status === "loading") return <Loading />;
  return <Navigate to={user ? "/dashboard" : "/trips"} replace />;
}
