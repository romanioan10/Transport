import { useEffect, useRef, useState } from 'react';
import { apiFetch } from '../../shared/src/support/api/client';
import { errorMessage } from '../../shared/src/support/lib/format';
type Report = { id: string; status: string; result?: Record<string, string | number> };
export default function ManifestButton({ tripId }: { tripId: string }) {
  const [report, setReport] = useState<Report | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const abort = useRef<AbortController | null>(null);
  useEffect(() => () => abort.current?.abort(), []);
  async function generate() {
    setBusy(true); setError(''); setReport(null);
    const controller = new AbortController(); abort.current = controller;
    try {
      const job = await apiFetch<Report>(`/trips/${tripId}/manifest`, { method: 'POST', signal: controller.signal });
      setReport(job);
      for (let attempt = 0; attempt < 60 && !controller.signal.aborted; attempt++) {
        await new Promise(resolve => setTimeout(resolve, 1000));
        const next = await apiFetch<Report>(`/reports/${job.id}`, { signal: controller.signal });
        setReport(next);
        if (next.status === 'COMPLETED') return;
        if (next.status === 'FAILED') throw new Error('Manifest generation failed. Please try again.');
      }
      if (!controller.signal.aborted) throw new Error('The report is still processing. Try again shortly.');
    } catch (e) { if (!controller.signal.aborted) setError(errorMessage(e)); }
    finally { if (!controller.signal.aborted) setBusy(false); }
  }
  return <section className="panel"><h2>Trip manifest summary</h2>
    <p>Generate a summary of confirmed passengers and approved cargo.</p>
    <button className="btn secondary" disabled={busy} onClick={() => void generate()}>{busy ? 'Generating…' : 'Generate summary'}</button>
    {error && <p role="alert">{error}</p>}
    {report?.result && <dl>{Object.entries(report.result).map(([key, value]) => <div key={key}><dt>{key.replace(/([A-Z])/g, ' $1')}</dt><dd>{String(value)}</dd></div>)}</dl>}
    {busy && <p role="status">Preparing your manifest…</p>}
  </section>;
}
