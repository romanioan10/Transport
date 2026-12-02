import { useState } from 'react';
import type { FormEvent } from 'react';
import { trailerApi } from '../../shared/src/support/api/operations';
import type { Trailer } from '../../shared/src/support/api/operations';
import { useResource } from '../../shared/src/support/hooks/useResource';
import { useToast } from '../../shared/src/support/context/toast';
import { errorMessage } from '../../shared/src/support/lib/format';
import { PageHeading, Loading, ErrorState, EmptyState, StatusBadge } from '../../shared/src/support/components/ui';
export default function TrailersPage() {
 const r=useResource(trailerApi.list), toast=useToast();
 const [editing,setEditing]=useState<Trailer|null>(null),[visible,setVisible]=useState(false),[busy,setBusy]=useState(false);
 async function save(e:FormEvent<HTMLFormElement>) { e.preventDefault(); const f=new FormData(e.currentTarget); setBusy(true); try {
  await trailerApi.save({registrationNumber:String(f.get('registration')),volumeCapacityCm3:Number(f.get('volume'))*1000000,weightCapacityKg:Number(f.get('weight')),status:f.get('status') as Trailer['status']},editing?.id);
  toast('Trailer saved.'); setVisible(false);r.refresh();
 } catch(e) {toast(errorMessage(e),'error');} finally {setBusy(false);} }
 return <div className="page-stack"><PageHeading title="Trailers" description="Manage cargo resources and their operational availability." actions={<button className="btn primary" onClick={()=>{setEditing(null);setVisible(true);}}>Add trailer</button>}/>
 {visible&&<section className="panel"><h2>{editing?'Edit trailer':'New trailer'}</h2><form className="form form-row" onSubmit={save} key={editing?.id||'new'}><label>Registration<input name="registration" required maxLength={100} defaultValue={editing?.registrationNumber}/></label><label>Volume (m³)<input name="volume" type="number" min="0" step="0.000001" required defaultValue={(editing?.volumeCapacityCm3||0)/1000000}/></label><label>Usable weight (kg)<input name="weight" type="number" min="0" step="0.01" required defaultValue={editing?.weightCapacityKg||0}/></label><label>Status<select name="status" defaultValue={editing?.status||'ACTIVE'}>{['ACTIVE','INACTIVE','MAINTENANCE'].map(s=><option key={s}>{s}</option>)}</select></label><div className="row-actions"><button className="btn primary" disabled={busy}>Save trailer</button><button className="btn secondary" type="button" onClick={()=>setVisible(false)}>Cancel</button></div></form></section>}
 {r.loading?<Loading/>:r.error?<ErrorState message={r.error} retry={r.refresh}/>:<section className="panel">{!r.data?.length?<EmptyState title="No trailers" description="Add a trailer to extend trip cargo capacity."/>:<div className="table-wrap"><table><thead><tr><th>Registration</th><th>Volume</th><th>Weight</th><th>Status</th><th>Actions</th></tr></thead><tbody>{r.data.map(t=><tr key={t.id}><td><strong>{t.registrationNumber}</strong></td><td>{t.volumeCapacityCm3/1000000} m³</td><td>{t.weightCapacityKg} kg</td><td><StatusBadge status={t.status}/></td><td><button className="btn secondary small" onClick={()=>{setEditing(t);setVisible(true);}}>Edit</button> <button className="btn ghost small danger-text" disabled={busy} onClick={async()=>{if(!window.confirm('Delete this unused trailer? Trailers with trip history must be deactivated.'))return;setBusy(true);try{await trailerApi.remove(t.id);r.refresh();}catch(e){toast(errorMessage(e),'error');}finally{setBusy(false);}}}>Delete</button></td></tr>)}</tbody></table></div>}</section>}</div>;
}
