import { useCallback, useState } from "react";
import type { FormEvent } from "react";
import { userApi } from "../../shared/src/support/api/endpoints";
import { useAuth } from "../../shared/src/support/context/auth";
import { useToast } from "../../shared/src/support/context/toast";
import { useResource } from "../../shared/src/support/hooks/useResource";
import { date, errorMessage, fullName, initials } from "../../shared/src/support/lib/format";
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
import type { UserDto, UserRole, UserStatus } from "../../shared/src/support/types";

export default function PeoplePage() {
  const { user: me, refresh: refreshAuth } = useAuth();
  const loader = useCallback(() => userApi.list(), []);
  const resource = useResource(loader);
  const [search, setSearch] = useState("");
  const [role, setRole] = useState("ALL");
  const [status, setStatus] = useState("ALL");
  const [editing, setEditing] = useState<UserDto | "new" | null>(null);
  const [details, setDetails] = useState<UserDto | null>(null);
  const [deleting, setDeleting] = useState<UserDto | null>(null);
  const [pending, setPending] = useState<number | null>(null);
  const toast = useToast();
  const filtered = (resource.data || []).filter(
    (user) =>
      `${fullName(user)} ${user.email} ${user.phoneNumber || ""}`
        .toLowerCase()
        .includes(search.toLowerCase()) &&
      (role === "ALL" || user.role === role) &&
      (status === "ALL" || user.status === status),
  );
  async function change(
    user: UserDto,
    action: () => Promise<unknown>,
    message: string,
  ) {
    setPending(user.id);
    try {
      await action();
      toast(message);
      resource.refresh();
      if (user.id === me?.id) await refreshAuth();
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
      await userApi.remove(deleting.id);
      toast("Account disabled. History has been retained.");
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
        eyebrow="GOOD PEOPLE. GREAT JOURNEYS."
        title="Users"
        description="Manage user accounts, roles, and access."
        actions={
          <button className="btn primary" onClick={() => setEditing("new")}>
            <Icon name="plus" />
            Add user
          </button>
        }
      />
      <div className="filter-panel">
        <SearchField
          value={search}
          onChange={setSearch}
          placeholder="Search a name, email, or phone…"
        />
        <label className="filter-field">
          <span>Role</span>
          <select
            value={role}
            onChange={(event) => setRole(event.target.value)}
          >
            <option value="ALL">Everyone</option>
            <option value="DRIVER">Drivers</option>
            <option value="CLIENT">Clients</option>
            <option value="ADMIN">Admins</option>
          </select>
        </label>
        <label className="filter-field">
          <span>Status</span>
          <select
            value={status}
            onChange={(event) => setStatus(event.target.value)}
          >
            <option value="ALL">All statuses</option>
            <option value="ACTIVE">Active</option>
            <option value="DISABLED">Disabled</option>
          </select>
        </label>
      </div>
      {resource.loading ? (
        <Loading label="Loading users..." />
      ) : resource.error ? (
        <ErrorState message={resource.error} retry={resource.refresh} />
      ) : filtered.length ? (
        <section className="panel table-panel">
          <div className="section-heading">
            <h2>
              Users <span className="count-pill">{filtered.length}</span>
            </h2>
            <span className="muted"></span>
          </div>
          <div className="table-scroll">
            <table>
              <thead>
                <tr>
                  <th>Person</th>
                  <th>Contact</th>
                  <th>Role</th>
                  <th>Status</th>
                  <th>Actions</th>
                </tr>
              </thead>
              <tbody>
                {filtered.map((user) => (
                  <tr key={user.id}>
                    <td>
                      <div className="person-cell">
                        <span
                          className={`avatar avatar-${user.role.toLowerCase()}`}
                        >
                          {initials(user)}
                        </span>
                        <span>
                          <button
                            className="table-link"
                            onClick={() => setDetails(user)}
                          >
                            {fullName(user)}
                            {user.id === me?.id && (
                              <span className="you-label">you</span>
                            )}
                          </button>
                          <small>Joined {date(user.createdAt)}</small>
                        </span>
                      </div>
                    </td>
                    <td>
                      <span>{user.email}</span>
                      <small>{user.phoneNumber || "No phone number"}</small>
                    </td>
                    <td>
                      <label className="sr-only" htmlFor={`role-${user.id}`}>
                        Role for {fullName(user)}
                      </label>
                      <select
                        className="inline-select"
                        id={`role-${user.id}`}
                        value={user.role}
                        disabled={pending === user.id}
                        onChange={(event) => {
                          const value = event.target.value as UserRole;
                          void change(
                            user,
                            () => userApi.updateRole(user.id, value),
                            "Account role updated.",
                          );
                        }}
                      >
                        <option value="CLIENT">Client</option>
                        <option value="DRIVER">Driver</option>
                        <option value="ADMIN">Admin</option>
                      </select>
                    </td>
                    <td>
                      <StatusBadge status={user.status} />
                    </td>
                    <td>
                      <div className="cell-actions">
                        {user.role !== "CLIENT" && (
                          <button
                            className="icon-button"
                            aria-label={`Edit ${fullName(user)}`}
                            onClick={() => setEditing(user)}
                          >
                            <Icon name="edit" size={17} />
                          </button>
                        )}
                        <button
                          className="btn ghost small"
                          disabled={pending === user.id}
                          onClick={() =>
                            void change(
                              user,
                              () =>
                                userApi.updateStatus(
                                  user.id,
                                  user.status === "ACTIVE"
                                    ? "DISABLED"
                                    : "ACTIVE",
                                ),
                              user.status === "ACTIVE"
                                ? "Account disabled."
                                : "Account enabled.",
                            )
                          }
                        >
                          {pending === user.id
                            ? "Updating…"
                            : user.status === "ACTIVE"
                              ? "Disable"
                              : "Enable"}
                        </button>
                        <button
                          className="icon-button danger-text"
                          aria-label={`Delete ${fullName(user)}`}
                          disabled={user.id === me?.id || pending === user.id}
                          onClick={() => setDeleting(user)}
                        >
                          <Icon name="trash" size={17} />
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
            icon="users"
            title="No matching users"
            description="Try another name, role, or account status."
          />
        </section>
      )}
      {editing && (
        <PersonModal
          user={editing === "new" ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={() => {
            setEditing(null);
            resource.refresh();
            void refreshAuth();
          }}
        />
      )}
      {details && (
        <Modal
          title={fullName(details)}
          description={details.email}
          onClose={() => setDetails(null)}
        >
          <div className="person-detail">
            <span
              className={`avatar large-avatar avatar-${details.role.toLowerCase()}`}
            >
              {initials(details)}
            </span>
            <div className="actions">
              <StatusBadge status={details.role} />
              <StatusBadge status={details.status} />
            </div>
            <dl className="detail-list">
              <div>
                <dt>Phone number</dt>
                <dd>{details.phoneNumber || "Not provided"}</dd>
              </div>
              <div>
                <dt>Joined</dt>
                <dd>{date(details.createdAt)}</dd>
              </div>
            </dl>
          </div>
          <div className="modal-actions">
            <button className="btn primary" onClick={() => setDetails(null)}>
              Done
              <Icon name="check" size={16} />
            </button>
          </div>
        </Modal>
      )}
      {deleting && (
        <ConfirmDialog
          title={`Disable ${fullName(deleting)}?`}
          description="This disables the account and prevents further sign-in. Existing trips, bookings and assignment history are retained."
          label="Disable account"
          onClose={() => setDeleting(null)}
          onConfirm={() => void remove()}
          busy={pending !== null}
        />
      )}
    </div>
  );
}

function PersonModal({
  user,
  onClose,
  onSaved,
}: {
  user: UserDto | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [form, setForm] = useState({
    firstName: user?.firstName || "",
    lastName: user?.lastName || "",
    phoneNumber: user?.phoneNumber || "",
    email: "",
    password: "",
    role: "DRIVER" as UserRole,
    status: "ACTIVE" as UserStatus,
  });
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const toast = useToast();
  async function submit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      const profile = {
        firstName: form.firstName,
        lastName: form.lastName,
        phoneNumber: form.phoneNumber.trim() || null,
      };
      if (user) await userApi.updateProfile(user.id, profile);
      else
        await userApi.create({ ...form, ...profile, email: form.email.trim() });
      toast(user ? "Profile updated." : "User created.");
      onSaved();
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  return (
    <Modal
      title={user ? "Update profile" : "Add user"}
      description={
        user
          ? user.email
          : "Create an account for a driver, client, or teammate."
      }
      onClose={onClose}
      busy={pending}
    >
      <form className="form" onSubmit={submit}>
        <div className="form-row">
          <label>
            First name
            <input
              required
              value={form.firstName}
              onChange={(event) =>
                setForm({ ...form, firstName: event.target.value })
              }
            />
          </label>
          <label>
            Last name
            <input
              required
              value={form.lastName}
              onChange={(event) =>
                setForm({ ...form, lastName: event.target.value })
              }
            />
          </label>
        </div>
        <label>
          Phone number <span className="optional">optional</span>
          <input
            type="tel"
            minLength={7}
            maxLength={20}
            value={form.phoneNumber}
            onChange={(event) =>
              setForm({ ...form, phoneNumber: event.target.value })
            }
            placeholder="+40 712 345 678"
          />
        </label>
        {!user && (
          <>
            <label>
              Email address
              <input
                type="email"
                autoComplete="off"
                required
                value={form.email}
                onChange={(event) =>
                  setForm({ ...form, email: event.target.value })
                }
                placeholder="person@example.com"
              />
            </label>
            <label>
              Temporary password
              <input
                type="password"
                autoComplete="new-password"
                required
                minLength={6}
                value={form.password}
                onChange={(event) =>
                  setForm({ ...form, password: event.target.value })
                }
              />
              <span className="field-hint">
                The person can sign in using this password. Use at least 6
                characters.
              </span>
            </label>
            <div className="form-row">
              <label>
                Role
                <select
                  value={form.role}
                  onChange={(event) =>
                    setForm({ ...form, role: event.target.value as UserRole })
                  }
                >
                  <option value="DRIVER">Driver</option>
                  <option value="CLIENT">Client</option>
                  <option value="ADMIN">Admin</option>
                </select>
              </label>
              <label>
                Account status
                <select
                  value={form.status}
                  onChange={(event) =>
                    setForm({
                      ...form,
                      status: event.target.value as UserStatus,
                    })
                  }
                >
                  <option value="ACTIVE">Active</option>
                  <option value="DISABLED">Disabled</option>
                </select>
              </label>
            </div>
          </>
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
            {pending ? "Saving…" : user ? "Save changes" : "Create account"}
            <Icon name="check" size={16} />
          </button>
        </div>
      </form>
    </Modal>
  );
}
