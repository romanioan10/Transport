import { useEffect } from 'react';
import { useAuth } from '../context/auth';
import { useToast } from '../context/toast';

/** Fetch-based SSE preserves bearer authentication without putting tokens in URLs. */
export default function NotificationBridge() {
  const { user } = useAuth();
  const toast = useToast();
  useEffect(() => {
    if (!user) return;
    const abort = new AbortController();
    const key = `notification-cursor:${user.id}`;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const wait = () => new Promise<void>(resolve => {
      timer = setTimeout(resolve, 3000);
      abort.signal.addEventListener('abort', () => { clearTimeout(timer); resolve(); }, { once: true });
    });
    async function connect() {
      while (!abort.signal.aborted) {
        try {
          const token = localStorage.getItem('token');
          if (!token) return;
          const response = await fetch('/api/notifications/stream', {
            headers: { Authorization: `Bearer ${token}`, 'Last-Event-ID': sessionStorage.getItem(key) || '0' },
            signal: abort.signal,
          });
          // A response from a previous login must not clear the new session.
          if (abort.signal.aborted || localStorage.getItem('token') !== token) {
            await response.body?.cancel();
            return;
          }
          if (response.status === 401) { window.dispatchEvent(new Event('auth:expired')); return; }
          if (!response.ok || !response.body) throw new Error('Notification connection unavailable');
          const reader = response.body.getReader();
          const decoder = new TextDecoder();
          let buffer = '';
          while (!abort.signal.aborted) {
            const { done, value } = await reader.read();
            if (done) break;
            buffer += decoder.decode(value, { stream: true });
            buffer = buffer.replaceAll('\r\n', '\n');
            let end: number;
            while ((end = buffer.indexOf('\n\n')) >= 0) {
              const frame = buffer.slice(0, end); buffer = buffer.slice(end + 2);
              const id = frame.split('\n').find(l => l.startsWith('id:'))?.slice(3).trim();
              const data = frame.split('\n').filter(l => l.startsWith('data:')).map(l => l.slice(5).trim()).join('\n');
              if (id && data && Number(id) > Number(sessionStorage.getItem(key) || 0)) {
                const notice = JSON.parse(data) as { message: string };
                sessionStorage.setItem(key, id);
                toast(notice.message);
                window.dispatchEvent(new Event('transport:notification'));
              }
            }
          }
        } catch { /* Connection failures reconnect; durable inbox provides replay. */ }
        if (!abort.signal.aborted) await wait();
      }
    }
    void connect();
    return () => { abort.abort(); clearTimeout(timer); };
  }, [user, toast]);
  return null;
}
