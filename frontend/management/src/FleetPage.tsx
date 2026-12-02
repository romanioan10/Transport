import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { Link } from "react-router-dom";
import { vehicleApi } from "../../shared/src/support/api/endpoints";
import { useResource } from "../../shared/src/support/hooks/useResource";
import { useToast } from "../../shared/src/support/context/toast";
import { errorMessage, fullName } from "../../shared/src/support/lib/format";
import {
  Alert,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  Loading,
  Modal,
  PageHeading,
  SearchField,
} from "../../shared/src/support/components/ui";
import Icon from "../../shared/src/support/components/Icon";
import type { VehicleDto } from "../../shared/src/support/types";

export default function FleetPage() {
  const loader = useCallback(() => vehicleApi.list(), []);
  const resource = useResource(loader);
  const [search, setSearch] = useState("");
  const [filter, setFilter] = useState("ALL");
  const [editing, setEditing] = useState<VehicleDto | "new" | null>(null);
  const [deleting, setDeleting] = useState<VehicleDto | null>(null);
  const [pending, setPending] = useState<number | null>(null);
  const toast = useToast();
  const filtered = (resource.data || []).filter(
    (vehicle) =>
      `${vehicle.licensePlate} ${vehicle.model} ${vehicle.driver ? fullName(vehicle.driver) : ""}`
        .toLowerCase()
        .includes(search.toLowerCase()) &&
      (filter === "ALL" || vehicle.active === (filter === "ACTIVE")),
  );
  async function toggle(vehicle: VehicleDto) {
    setPending(vehicle.id);
    try {
      await vehicleApi.updateStatus(vehicle.id, !vehicle.active);
      toast(
        vehicle.active
          ? "Vehicle marked inactive."
          : "Vehicle is active and ready to go.",
      );
      resource.refresh();
    } catch (error) {
      toast(errorMessage(error), "error");
    } finally {
      setPending(null);
    }
  }
  async function remove() {
    if (!deleting) return;
    setPending(deleting.id);
    try {
      await vehicleApi.remove(deleting.id);
      toast("Vehicle deleted.");
      setDeleting(null);
      resource.refresh();
    } catch (error) {
      toast(errorMessage(error), "error");
    } finally {
      setPending(null);
    }
  }
  return (
    <div className="page-stack">
      <PageHeading
        eyebrow="THE WHEELS BEHIND EVERY JOURNEY"
        title="Vehicles"
        description="Manage vehicles, passenger capacity, and availability."
        actions={
          <button className="btn primary" onClick={() => setEditing("new")}>
            <Icon name="plus" />
            Add vehicle
          </button>
        }
      />
      <div className="filter-panel">
        <SearchField
          value={search}
          onChange={setSearch}
          placeholder="Search registration, model, or driver…"
        />
        <div className="filter-tabs compact" aria-label="Filter vehicles">
          {[
            ["ALL", "All vehicles"],
            ["ACTIVE", "Active"],
            ["INACTIVE", "Inactive"],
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
        <Loading label="Loading vehicles..." />
      ) : resource.error ? (
        <ErrorState message={resource.error} retry={resource.refresh} />
      ) : filtered.length ? (
        <section className="panel table-panel">
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Registration</th>
                  <th>Model</th>
                  <th>Seats</th>
                  <th>Driver</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((vehicle) => (
                  <tr key={vehicle.id}>
                    <td>
                      <strong>{vehicle.licensePlate}</strong>
                    </td>
                    <td>{vehicle.model}</td>
                    <td>{vehicle.passengerCapacity}</td>
                    <td>
                      {vehicle.driver ? fullName(vehicle.driver) : "Unassigned"}
                    </td>
                    <td>
                      <label><span className="sr-only">Status for {vehicle.licensePlate}</span><select aria-label={`Status for ${vehicle.licensePlate}`} value={vehicle.status} disabled={pending!==null} onChange={async e=>{setPending(vehicle.id);try{await vehicleApi.operationalStatus(vehicle.id,e.target.value as VehicleDto['status']);resource.refresh();}catch(error){toast(errorMessage(error),'error');}finally{setPending(null);}}}>{['ACTIVE','INACTIVE','MAINTENANCE'].map(s=><option key={s}>{s}</option>)}</select></label>
                    </td>
                    <td>
                      <div className="cell-actions">
                        <button
                          className="btn secondary small"
                          onClick={() => setEditing(vehicle)}
                        >
                          Edit
                        </button>
                        <button
                          className="btn ghost small"
                          disabled={pending === vehicle.id}
                          onClick={() => void toggle(vehicle)}
                        >
                          {pending === vehicle.id
                            ? "Updating..."
                            : vehicle.active
                              ? "Deactivate"
                              : "Activate"}
                        </button>
                        <Link
                          className="btn ghost small"
                          to="/assignments"
                          aria-label={
                            "Manage assignments for " + vehicle.licensePlate
                          }
                        >
                          Assign driver
                        </Link>
                        <button
                          className="icon-button danger-text"
                          aria-label={"Delete vehicle " + vehicle.licensePlate}
                          disabled={pending === vehicle.id}
                          onClick={() => setDeleting(vehicle)}
                        >
                          <Icon name="trash" size={16} />
                        </button>
                      </div>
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
            icon="truck"
            title={
              resource.data?.length ? "No matching vehicles" : "No vehicles yet"
            }
            description={
              resource.data?.length
                ? "Try another search or status."
                : "Add vehicle, set its passenger capacity, and start planning."
            }
            action={
              !resource.data?.length ? (
                <button
                  className="btn primary"
                  onClick={() => setEditing("new")}
                >
                  <Icon name="plus" />
                  Add your first vehicle
                </button>
              ) : undefined
            }
          />
        </section>
      )}
      <div className="info-note">
        <Icon name="info" size={18} />
        Keep vehicles with trip history in your fleet and mark them inactive
        when they're no longer in use.
      </div>
      {editing && (
        <VehicleModal
          vehicle={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            resource.refresh();
          }}
        />
      )}
      {deleting && (
        <ConfirmDialog
          title={`Delete ${deleting.licensePlate}?`}
          description="Only unused vehicles can be permanently deleted. Vehicles with assignment or trip history must be deactivated to preserve records."
          label="Delete vehicle"
          onClose={() => setDeleting(null)}
          onConfirm={() => void remove()}
          busy={pending !== null}
        />
      )}
    </div>
  );
}

function VehicleModal({
  vehicle,
  onClose,
  onSaved,
}: {
  vehicle: VehicleDto | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [form, setForm] = useState({
    licensePlate: vehicle?.licensePlate || "",
    model: vehicle?.model || "",
    passengerCapacity: vehicle?.passengerCapacity ?? 0,
    capacityVolume: vehicle?.capacityVolume ?? 0,
    capacityWeight: vehicle?.capacityWeight ?? 0,
    active: vehicle?.active ?? true,
  });
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const toast = useToast();
  async function submit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      if (vehicle) await vehicleApi.update(vehicle.id, form);
      else await vehicleApi.create(form);
      toast(vehicle ? "Vehicle details updated." : "Vehicle created.");
      onSaved();
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  return (
    <Modal
      title={vehicle ? "Edit vehicle" : "Add vehicle"}
      description="Enter the vehicle details and capacity."
      onClose={onClose}
      busy={pending}
    >
      <form className="form" onSubmit={submit}>
        <div className="form-row">
          <label>
            Registration number
            <input
              required
              maxLength={255}
              value={form.licensePlate}
              onChange={(event) =>
                setForm({ ...form, licensePlate: event.target.value })
              }
              placeholder="e.g. CJ 12 ABC"
            />
          </label>
          <label>
            Model
            <input
              required
              maxLength={255}
              value={form.model}
              onChange={(event) =>
                setForm({ ...form, model: event.target.value })
              }
              placeholder="e.g. Mercedes Sprinter"
            />
          </label>
        </div>
        <label>
          Passenger seats
          <input
            required
            type="number"
            min={0}
            max={2147483647}
            step={1}
            value={form.passengerCapacity}
            onChange={(event) =>
              setForm({
                ...form,
                passengerCapacity: Number(event.target.value),
              })
            }
          />
          <span className="field-hint">
            Passenger seats available for bookings, excluding the driver.
          </span>
        </label>
        <div className="form-row">
          <label>
            Cargo volume capacity (cm³)
            <input
              required
              type="number"
              min={0}
              step="any"
              value={form.capacityVolume}
              onChange={(event) =>
                setForm({ ...form, capacityVolume: Number(event.target.value) })
              }
            />
          </label>
          <label>
            Cargo weight capacity (kg)
            <input
              required
              type="number"
              min={0}
              step="any"
              value={form.capacityWeight}
              onChange={(event) =>
                setForm({ ...form, capacityWeight: Number(event.target.value) })
              }
            />
          </label>
        </div>
        {vehicle && (
          <label>
            Status
            <select
              value={form.active ? "active" : "inactive"}
              onChange={(event) =>
                setForm({ ...form, active: event.target.value === "active" })
              }
            >
              <option value="active">Active</option>
              <option value="inactive">Inactive</option>
            </select>
          </label>
        )}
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
            {pending ? "Saving…" : vehicle ? "Save changes" : "Add vehicle"}
            <Icon name="check" size={16} />
          </button>
        </div>
      </form>
    </Modal>
  );
}
