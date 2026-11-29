import { useState } from "react";
import type { FormEvent } from "react";
import { Link, Navigate, useLocation, useNavigate } from "react-router-dom";
import { authApi } from "../api/endpoints";
import { useAuth } from "../context/auth";
import { errorMessage } from "../lib/format";
import { Alert, Brand } from "../components/ui";
import Icon from "../components/Icon";

export default function AuthPage({ mode }: { mode: "login" | "register" }) {
  const register = mode === "register";
  const { user, signIn } = useAuth();
  const [form, setForm] = useState({
    email: "",
    password: "",
    firstName: "",
    lastName: "",
    phoneNumber: "",
  });
  const [visible, setVisible] = useState(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  const navigate = useNavigate();
  const location = useLocation();
  const from =
    typeof location.state?.from === "string" &&
    location.state.from.startsWith("/") &&
    !location.state.from.startsWith("//")
      ? location.state.from
      : "/dashboard";
  function change(key: keyof typeof form, value: string) {
    setForm((previous) => ({ ...previous, [key]: value }));
  }
  async function submit(event: FormEvent) {
    event.preventDefault();
    setPending(true);
    setError("");
    try {
      const result = register
        ? await authApi.register({
            ...form,
            email: form.email.trim(),
            phoneNumber: form.phoneNumber.trim() || null,
          })
        : await authApi.login(form.email.trim(), form.password);
      await signIn(result.token);
      navigate(from, { replace: true });
    } catch (error) {
      setError(errorMessage(error));
    } finally {
      setPending(false);
    }
  }
  if (user) return <Navigate to={from} replace />;
  return (
    <main className="auth-layout">
      <section className="auth-card">
        <Brand />
        <p className="auth-context">
          {register ? "CLIENT REGISTRATION" : "ACCOUNT ACCESS"}
        </p>
        <h1>{register ? "Create an account" : "Sign in"}</h1>
        <p className="auth-intro">
          {register
            ? "Register to book trips and manage your reservations."
            : "Enter your account details to continue."}
        </p>
        <form onSubmit={submit} className="form">
          {register && (
            <div className="form-row">
              <label>
                First name
                <input
                  autoComplete="given-name"
                  required
                  value={form.firstName}
                  onChange={(event) => change("firstName", event.target.value)}
                />
              </label>
              <label>
                Last name
                <input
                  autoComplete="family-name"
                  required
                  value={form.lastName}
                  onChange={(event) => change("lastName", event.target.value)}
                />
              </label>
            </div>
          )}
          <label>
            Email address
            <input
              type="email"
              autoComplete="email"
              required
              value={form.email}
              onChange={(event) => change("email", event.target.value)}
              placeholder="you@example.com"
            />
          </label>
          <label>
            Password
            <span className="password-field">
              <input
                type={visible ? "text" : "password"}
                autoComplete={register ? "new-password" : "current-password"}
                required
                minLength={register ? 6 : undefined}
                value={form.password}
                onChange={(event) => change("password", event.target.value)}
              />
              <button
                type="button"
                className="icon-button"
                aria-label={visible ? "Hide password" : "Show password"}
                aria-pressed={visible}
                onClick={() => setVisible((value) => !value)}
              >
                <Icon name="eye" size={18} />
              </button>
            </span>
            {register && (
              <span className="field-hint">At least 6 characters.</span>
            )}
          </label>
          {register && (
            <label>
              Phone number <span className="optional">optional</span>
              <input
                type="tel"
                autoComplete="tel"
                maxLength={20}
                minLength={7}
                value={form.phoneNumber}
                onChange={(event) => change("phoneNumber", event.target.value)}
                placeholder="+40 712 345 678"
              />
            </label>
          )}
          {error && <Alert>{error}</Alert>}
          <button className="btn primary full-width" disabled={pending}>
            {pending
              ? "Please wait..."
              : register
                ? "Create account"
                : "Sign in"}
          </button>
        </form>
        <p className="auth-switch">
          {register ? "Already have an account?" : "Don't have an account?"}{" "}
          <Link to={register ? "/login" : "/register"} state={{ from }}>
            {register ? "Sign in" : "Register"}
          </Link>
        </p>
        <Link to="/trips" className="auth-browse">
          Browse available trips
        </Link>
      </section>
    </main>
  );
}
