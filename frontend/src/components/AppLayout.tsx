import { useCallback, useEffect, useRef, useState } from "react";
import type { ReactNode } from "react";
import { Link, NavLink, Outlet, useLocation, useNavigate } from "react-router-dom";
import { useAuth } from "../context/auth";
import { useNow } from "../hooks/useNow";
import Icon from "./Icon";
import type { IconName } from "./Icon";
import { Brand } from "./ui";
import { fullName, initials } from "../lib/format";

type NavigationLink = { to: string; label: string; icon: IconName };

function NavigationGroup({ title, links, onNavigate }: {
  title: string; links: NavigationLink[]; onNavigate?: () => void;
}) {
  if (!links.length) return null;
  return (
    <div className="navigation-group">
      <p className="navigation-label">{title}</p>
      {links.map((link) => (
        <NavLink key={link.to} to={link.to} onClick={onNavigate}
          className={({ isActive }) => `nav-link${isActive ? " active" : ""}`}>
          <Icon name={link.icon} size={19} /><span>{link.label}</span>
        </NavLink>
      ))}
    </div>
  );
}

function NavigationDrawer({ children, onClose }: { children: ReactNode; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialog = ref.current;
    const previousFocus = document.activeElement as HTMLElement | null;
    const previousOverflow = document.body.style.overflow;
    dialog?.showModal();
    document.body.style.overflow = "hidden";
    return () => {
      dialog?.close();
      document.body.style.overflow = previousOverflow;
      if (previousFocus?.isConnected && previousFocus.getClientRects().length) previousFocus.focus();
    };
  }, []);
  return (
    <dialog ref={ref} id="mobile-navigation" className="navigation-drawer"
      aria-label="Main navigation" onCancel={(event) => { event.preventDefault(); onClose(); }}
      onClick={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <div className="drawer-content">
        <div className="drawer-heading">
          <Brand />
          <button type="button" className="icon-button" aria-label="Close navigation" onClick={onClose}><Icon name="x" /></button>
        </div>
        {children}
      </div>
    </dialog>
  );
}

export default function AppLayout() {
  const { user, signOut } = useAuth();
  const location = useLocation();
  const [menu, setMenu] = useState({ locationKey: location.key, open: false });
  const navigate = useNavigate();
  const now = useNow();
  if (menu.locationKey !== location.key) {
    setMenu({ locationKey: location.key, open: false });
  }
  const open = menu.locationKey === location.key && menu.open;
  const closeMenu = useCallback(() => setMenu((current) => ({ ...current, open: false })), []);
  useEffect(() => {
    const breakpoint = window.matchMedia("(min-width: 1051px)");
    const closeOnResize = () => closeMenu();
    breakpoint.addEventListener("change", closeOnResize);
    return () => breakpoint.removeEventListener("change", closeOnResize);
  }, [closeMenu]);

  const workspace: NavigationLink[] = [
    ...(user ? [{ to: "/dashboard", label: "Overview", icon: "overview" as const }] : []),
    { to: "/trips", label: user?.role === "DRIVER" ? "My trips" : "Trips", icon: "route" },
    ...(user && user.role !== "DRIVER" ? [
      { to: "/bookings", label: user.role === "ADMIN" ? "Bookings" : "My bookings", icon: "ticket" as const },
      { to: "/packages", label: "Packages", icon: "package" as const },
    ] : []),
  ];
  const resources: NavigationLink[] = user?.role === "ADMIN" ? [
    { to: "/fleet", label: "Vehicles", icon: "truck" },
    { to: "/trailers", label: "Trailers", icon: "trailer" },
    { to: "/driver-operations", label: "Drivers", icon: "steering" },
    { to: "/people", label: "Users", icon: "users" },
  ] : [];
  const account: NavigationLink[] = user ? [
    { to: "/notifications", label: "Inbox", icon: "bell" },
    { to: "/profile", label: "My profile", icon: "user" },
  ] : [];
  const currentPage = [...workspace, ...resources, ...account].find(
    (link) => location.pathname === link.to || location.pathname.startsWith(`${link.to}/`),
  )?.label || "Workspace";
  const roleLabel = user?.role === "ADMIN" ? "Administrator" : user?.role === "DRIVER" ? "Driver" : "Client";
  const navigation = (onNavigate?: () => void) => <>
    <NavigationGroup title="Workspace" links={workspace} onNavigate={onNavigate} />
    <NavigationGroup title="Resources" links={resources} onNavigate={onNavigate} />
    <NavigationGroup title="Account" links={account} onNavigate={onNavigate} />
  </>;
  return (
    <div className="app-layout">
      <a className="skip-link" href="#main-content">Skip to content</a>
      <aside className="app-sidebar" aria-label="Workspace sidebar">
        <div className="sidebar-brand"><Brand /></div>
        <nav className="sidebar-navigation" aria-label="Main navigation">{navigation()}</nav>
        <div className="sidebar-footer">
          <span className="workspace-symbol"><Icon name="route" size={19} /></span>
          <div><strong>Transport workspace</strong><small>{user ? `${roleLabel} access` : "Explore available journeys"}</small></div>
        </div>
      </aside>
      <div className="workspace-content">
        <header className="app-header">
          <div className="header-main">
            <button type="button" className="icon-button mobile-menu"
              aria-label="Open navigation" aria-expanded={open} aria-controls="mobile-navigation"
              onClick={() => setMenu({ locationKey: location.key, open: true })}><Icon name="menu" /></button>
            <div className="header-mobile-brand"><Brand /></div>
            <div className="header-breadcrumb"><span>Workspace</span><Icon name="chevron" size={14} /><strong>{currentPage}</strong></div>
            <div className="account-actions">
              <span className="header-date"><Icon name="calendar" size={16} />
                {new Intl.DateTimeFormat(undefined, { weekday: "short", day: "numeric", month: "short" }).format(now)}
              </span>
              {user ? <>
                <Link to="/notifications" className="icon-button header-inbox" aria-label="Open inbox"><Icon name="bell" /></Link>
                <Link to="/profile" className="profile-link" aria-label={`Profile for ${fullName(user)}`}>
                  <span className="account-avatar">{initials(user)}</span>
                  <span className="account-identity"><strong>{fullName(user) || "My profile"}</strong><small>{roleLabel}</small></span>
                </Link>
                <button type="button" className="icon-button" aria-label="Sign out"
                  onClick={() => { closeMenu(); signOut(); navigate("/login"); }}><Icon name="logout" size={18} /></button>
              </> : <Link className="btn primary small" to="/login">Sign in</Link>}
            </div>
          </div>
        </header>
        {open && <NavigationDrawer key={location.key} onClose={closeMenu}>
          <nav aria-label="Mobile navigation">{navigation(closeMenu)}</nav>
        </NavigationDrawer>}
        <main id="main-content" className="main-content" tabIndex={-1}><Outlet key={location.pathname} /></main>
        <footer className="workspace-footer"><span>Transport Management Platform</span></footer>
      </div>
    </div>
  );
}
