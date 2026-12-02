import { Component } from 'react';
import type { ReactNode } from 'react';
export default class RemoteBoundary extends Component<{ children: ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() { return { failed: true }; }
  render() {
    if (this.state.failed) return <main className="panel" role="alert">
      <h1>This screen could not load</h1><p>Please reload the application to try again.</p>
      <button className="btn primary" onClick={() => window.location.reload()}>Reload application</button>
    </main>;
    return this.props.children;
  }
}
