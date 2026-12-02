import { useState } from "react";
import type { FormEvent } from "react";
import { userApi } from "../../shared/src/support/api/endpoints";
import { useAuth } from "../../shared/src/support/context/auth";
import { useToast } from "../../shared/src/support/context/toast";
import { errorMessage } from "../../shared/src/support/lib/format";
import { Alert, PageHeading, StatusBadge } from "../../shared/src/support/components/ui";

export default function ProfilePage() {
  const { user, refresh } = useAuth();
  const [form, setForm] = useState({
    firstName: user!.firstName,
    lastName: user!.lastName,
    phoneNumber: user!.phoneNumber || "",
  });
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const toast = useToast();
  async function submit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      await userApi.updateMe({
        ...form,
        phoneNumber: form.phoneNumber.trim() || null,
      });
      await refresh();
      toast("Profile updated.");
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  return (
    <div className="page-stack">
      <PageHeading
        title="My profile"
        description="Update your name and contact details."
      />
      <section className="panel profile-panel">
        <div className="section-heading">
          <h2>Account details</h2>
          <div className="actions">
            <StatusBadge status={user!.role} />
            <StatusBadge status={user!.status} />
          </div>
        </div>
        <form className="form" onSubmit={submit}>
          <div className="form-row">
            <label>
              First name
              <input
                required
                autoComplete="given-name"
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
                autoComplete="family-name"
                value={form.lastName}
                onChange={(event) =>
                  setForm({ ...form, lastName: event.target.value })
                }
              />
            </label>
          </div>
          <label>
            Email address
            <input
              type="email"
              value={user!.email}
              readOnly
              className="read-only"
            />
            <span className="field-hint">
              Your sign-in email cannot be changed here.
            </span>
          </label>
          <label>
            Phone number <span className="optional">optional</span>
            <input
              type="tel"
              autoComplete="tel"
              minLength={7}
              maxLength={20}
              value={form.phoneNumber}
              onChange={(event) =>
                setForm({ ...form, phoneNumber: event.target.value })
              }
              placeholder="+40 712 345 678"
            />
          </label>
          {error && <Alert>{error}</Alert>}
          <div className="form-footer">
            <button className="btn primary" disabled={pending}>
              {pending ? "Saving..." : "Save changes"}
            </button>
          </div>
        </form>
      </section>
    </div>
  );
}
