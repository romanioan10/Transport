import { useCallback, useEffect, useState } from "react";
import { errorMessage } from "../lib/format";

export function useResource<T>(loader: () => Promise<T>) {
  const [revision, setRevision] = useState(0);
  const [state, setState] = useState<{
    source: typeof loader;
    data: T | null;
    loading: boolean;
    error: string;
  }>({ source: loader, data: null, loading: true, error: "" });
  useEffect(() => {
    let active = true;
    void Promise.resolve()
      .then(() => {
        if (!active) return;
        setState((previous) => ({
          source: loader,
          data: previous.source === loader ? previous.data : null,
          loading: true,
          error: "",
        }));
        return loader();
      })
      .then((data) => {
        if (active && data !== undefined)
          setState({ source: loader, data, loading: false, error: "" });
      })
      .catch((error) => {
        if (active)
          setState((previous) => ({
            ...previous,
            loading: false,
            error: errorMessage(error),
          }));
      });
    return () => {
      active = false;
    };
  }, [loader, revision]);
  const refresh = useCallback(() => setRevision((value) => value + 1), []);
  useEffect(() => {
    window.addEventListener('transport:notification', refresh);
    return () => window.removeEventListener('transport:notification', refresh);
  }, [refresh]);
  return {
    data: state.source === loader ? state.data : null,
    loading: state.source !== loader || state.loading,
    error: state.source === loader ? state.error : "",
    refresh,
  };
}
