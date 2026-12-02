import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { Link } from "react-router-dom";
import { assignmentApi, userApi, vehicleApi } from "../../shared/src/support/api/endpoints";
import { useResource } from "../../shared/src/support/hooks/useResource";
import { useToast } from "../../shared/src/support/context/toast";
import { dateTime, errorMessage, fullName, initials } from "../../shared/src/support/lib/format";
import {
  Alert,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Loading,
  Modal,
  PageHeading,
  SearchField,
  StatusBadge,
} from "../../shared/src/support/components/ui";
import Icon from "../../shared/src/support/components/Icon";
import type { AssignmentDto } from "../../shared/src/support/types";

export default function AssignmentsPage() {
  const [view, setView] = useState("active");
  const loader = useCallback(async () => {
    const [assignments, vehicles, drivers] = await Promise.all([
      view === "active"
        ? assignmentApi.listActive()
        : assignmentApi.listHistory(),
      vehicleApi.list(),
      userApi.drivers(),
    ]);
    return { assignments, vehicles, drivers };
  }, [view]);
  const resource = useResource(loader);
  const [search, setSearch] = useState("");
  const [creating, setCreating] = useState(false);
  const [ending, setEnding] = useState<AssignmentDto | null>(null);
  const [driver, setDriver] = useState("");
  const [vehicle, setVehicle] = useState("");
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const toast = useToast();
  const filtered = (resource.data?.assignments || []).filter((assignment) =>
    `${fullName(assignment.driver)} ${assignment.vehicle.licensePlate} ${assignment.vehicle.model}`
      .toLowerCase()
      .includes(search.toLowerCase()),
  );
  async function assign(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      await assignmentApi.assign(Number(vehicle), Number(driver));
      toast("Assignment created.");
      setCreating(false);
      setDriver("");
      setVehicle("");
      resource.refresh();
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  async function end() {
    if (!ending) return;
    setPending(true);
    try {
      await assignmentApi.unassign(ending.vehicle.id);
      toast("Assignment ended. Its history is preserved.");
      setEnding(null);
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
        eyebrow="THE RIGHT PEOPLE, THE RIGHT VEHICLES"
        title="Driver assignments"
        description="Manage standing driver and vehicle assignments."
        actions={
          <button
            className="btn primary"
            onClick={() => {
              setError("");
              setCreating(true);
            }}
            disabled={!resource.data}
          >
            <Icon name="plus" />
            New assignment
          </button>
        }
      />
      <div className="info-note">
        <Icon name="info" size={18} />
        <span>
          Planning a specific journey? Assign its driver and vehicle in{" "}
          <Link to="/trips">Trips</Link>.
        </span>
      </div>
      <div className="filter-panel">
        <SearchField
          value={search}
          onChange={setSearch}
          placeholder="Search a driver or vehicle…"
        />
        <div className="filter-tabs compact" aria-label="Assignment view">
          <button
            className={view === "active" ? "active" : ""}
            aria-pressed={view === "active"}
            onClick={() => setView("active")}
          >
            Active assignments
          </button>
          <button
            className={view === "history" ? "active" : ""}
            aria-pressed={view === "history"}
            onClick={() => setView("history")}
          >
            History
          </button>
        </div>
      </div>
      {resource.loading ? (
        <Loading />
      ) : resource.error ? (
        <ErrorState message={resource.error} retry={resource.refresh} />
      ) : filtered.length ? (
        <section className="panel table-panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Driver</th>
                  <th>Vehicle</th>
                  <th>Status</th>
                  <th>Assigned</th>
                  <th>Ended</th>
                  <th>Action</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((assignment) => (
                  <tr key={assignment.id}>
                    <td>
                      <div className="person-cell">
                        <span className="avatar small-avatar">
                          {initials(assignment.driver)}
                        </span>
                        <strong>{fullName(assignment.driver)}</strong>
                      </div>
                    </td>
                    <td>
                      <strong>{assignment.vehicle.licensePlate}</strong>
                      <small>{assignment.vehicle.model}</small>
                    </td>
                    <td>
                      <StatusBadge
                        status={assignment.active ? "ACTIVE" : "INACTIVE"}
                      />
                    </td>
                    <td>{dateTime(assignment.assignedAt)}</td>
                    <td>
                      {assignment.unassignedAt
                        ? dateTime(assignment.unassignedAt)
                        : "?"}
                    </td>
                    <td>
                      {assignment.active && (
                        <button
                          className="btn secondary small"
                          onClick={() => setEnding(assignment)}
                        >
                          End assignment
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      ) : (
        <section className="panel">
          <EmptyState
            icon="link"
            title="No assignments"
            description={
              search
                ? "No assignments match this search."
                : "Select a driver and vehicle to create an assignment."
            }
          />
        </section>
      )}
      {creating && resource.data && (
        <Modal
          title="New assignment"
          description="Any previous active pairing for either will be ended and kept in history."
          onClose={() => setCreating(false)}
          busy={pending}
        >
          <form className="form" onSubmit={assign}>
            <label>
              Vehicle
              <select
                required
                value={vehicle}
                onChange={(event) => setVehicle(event.target.value)}
              >
                <option value="">Choose an active vehicle</option>
                {resource.data.vehicles
                  .filter((value) => value.active)
                  .map((value) => (
                    <option key={value.id} value={value.id}>
                      {value.licensePlate} · {value.model}
                    </option>
                  ))}
              </select>
            </label>
            <label>
              Driver
              <select
                required
                value={driver}
                onChange={(event) => setDriver(event.target.value)}
              >
                <option value="">Choose an active driver</option>
                {resource.data.drivers
                  .filter((value) => value.status === "ACTIVE")
                  .map((value) => (
                    <option key={value.id} value={value.id}>
                      {fullName(value)}
                    </option>
                  ))}
              </select>
            </label>
            {error && <Alert>{error}</Alert>}
            <div className="modal-actions">
              <button
                className="btn secondary"
                type="button"
                disabled={pending}
                onClick={() => setCreating(false)}
              >
                Cancel
              </button>
              <button className="btn primary" disabled={pending}>
                {pending ? "Saving..." : "Create assignment"}
                <Icon name="link" size={16} />
              </button>
            </div>
          </form>
        </Modal>
      )}
      {ending && (
        <ConfirmDialog
          title="End this assignment?"
          description={`${fullName(ending.driver)} will no longer be paired with ${ending.vehicle.licensePlate}. The pairing will remain in assignment history.`}
          label="End assignment"
          onClose={() => setEnding(null)}
          onConfirm={() => void end()}
          busy={pending}
        />
      )}
    </div>
  );
}
