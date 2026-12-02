import { useState } from 'react';
import { Link } from 'react-router-dom';
import { notificationApi } from '../../shared/src/support/api/operations';
import { useResource } from '../../shared/src/support/hooks/useResource';
import { useToast } from '../../shared/src/support/context/toast';
import { dateTime,errorMessage } from '../../shared/src/support/lib/format';
import { PageHeading,Loading,ErrorState,EmptyState } from '../../shared/src/support/components/ui';
export default function NotificationsPage() {
 const r=useResource(notificationApi.list),toast=useToast(); const [busy,setBusy]=useState(false);
 return <div className="page-stack"><PageHeading title="Notifications" description="Updates about your trips, bookings and package requests." actions={<button className="btn secondary" onClick={r.refresh}>Refresh</button>}/>{r.loading?<Loading/>:r.error?<ErrorState message={r.error} retry={r.refresh}/>:<section className="panel">{!r.data?.length?<EmptyState title="You're up to date" description="Operational updates will appear here."/>:<div className="notice-list">{r.data.map(n=><article className={`notice ${n.read?'':'unread'}`} key={n.id}><div><h2>{n.title.replaceAll('_',' ').toLowerCase()}</h2><p>{n.message}</p><small>{dateTime(n.createdAt)}</small></div><div className="row-actions">{n.relatedEntityId&&<Link className="btn secondary small" to={`/trips/${n.relatedEntityId}`}>View trip</Link>}{!n.read&&<button className="btn primary small" disabled={busy} onClick={async()=>{setBusy(true);try{await notificationApi.read(n.id);r.refresh();}catch(e){toast(errorMessage(e),'error');}finally{setBusy(false);}}}>Mark read</button>}</div></article>)}</div>}</section>}</div>;
}
