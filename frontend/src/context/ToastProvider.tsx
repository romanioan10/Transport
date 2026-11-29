import { useCallback, useEffect, useState } from "react";
import type { ReactNode } from "react";
import { ToastContext } from "./toast";
import type { ToastKind } from "./toast";
import Icon from "../components/Icon";

export default function ToastProvider({ children }: { children: ReactNode }) {
  const [toast, setToast] = useState<{
    message: string;
    kind: ToastKind;
  } | null>(null);
  const show = useCallback(
    (message: string, kind: ToastKind = "success") =>
      setToast({ message, kind }),
    [],
  );
  useEffect(() => {
    if (!toast) return;
    const timer = window.setTimeout(
      () => setToast(null),
      toast.kind === "error" ? 12_000 : 6_000,
    );
    return () => clearTimeout(timer);
  }, [toast]);
  return (
    <ToastContext.Provider value={show}>
      {children}
      {toast && (
        <div
          className={`toast ${toast.kind}`}
          role={toast.kind === "error" ? "alert" : "status"}
        >
          <Icon name={toast.kind === "success" ? "check" : "info"} />
          <span>{toast.message}</span>
          <button
            className="icon-button"
            aria-label="Dismiss message"
            onClick={() => setToast(null)}
          >
            <Icon name="x" />
          </button>
        </div>
      )}
    </ToastContext.Provider>
  );
}
