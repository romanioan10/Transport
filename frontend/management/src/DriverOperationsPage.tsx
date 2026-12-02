import { useCallback,useState } from 'react';
import { profileApi } from '../../shared/src/support/api/operations';
import { userApi } from '../../shared/src/support/api/endpoints';
import { useResource } from '../../shared/src/support/hooks/useResource';
import { useToast } from '../../shared/src/support/context/toast';
import { errorMessage,fullName } from '../../shared/src/support/lib/format';
import { PageHeading,Loading,ErrorState } from '../../shared/src/support/components/ui';
export default function DriverOperationsPage(){
 const loader=useCallback(async()=>({users:await userApi.drivers(),profiles:await profileApi.list()}),[]),r=useResource(loader),toast=useToast();const [busy,setBusy]=useState(false);
 async function update(id:number,active:boolean,password?:string){setBusy(true);try{await profileApi.update(id,active,password);toast('Driver profile updated.');r.refresh();}catch(e){toast(errorMessage(e),'error');}finally{setBusy(false);}}
 return <div className="page-stack"><PageHeading title="Driver operations" description="Operational availability controls trip assignment. Account status controls sign-in access."/>{r.loading?<Loading/>:r.error?<ErrorState message={r.error} retry={r.refresh}/>:<section className="panel"><div className="table-wrap"><table><thead><tr><th>Driver</th><th>Account</th><th>Operational status</th><th>Actions</th></tr></thead><tbody>{r.data?.users.map(u=>{const active=r.data?.profiles.find(p=>p.userId===u.id)?.active??true;return <tr key={u.id}><td><strong>{fullName(u)}</strong><p>{u.phoneNumber||u.email}</p></td><td>{u.status}</td><td>{active?'Active':'Inactive'}</td><td><button disabled={busy} className="btn secondary small" onClick={()=>void update(u.id,!active)}>{active?'Set inactive':'Set active'}</button> <button disabled={busy} className="btn ghost small" onClick={()=>{const password=window.prompt('New temporary password (at least 12 characters, at most 72 UTF-8 bytes)');if(password)void update(u.id,active,password);}}>Reset temporary password</button></td></tr>;})}</tbody></table></div></section>}</div>;
}
