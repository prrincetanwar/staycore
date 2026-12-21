import {useEffect,useState} from 'react'
import {money,request,type Row} from './api'

const views:Record<string,string>={
  Occupancy:'admin/reports/occupancy',Collections:'admin/reports/revenue',Demand:'admin/reports/top-room-types',
  Rooms:'rooms?size=100',Types:'room-types',Maintenance:'maintenance',Rates:'pricing-rules',Coupons:'coupons',
  Staff:'users',Payments:'admin/reports/payment-summary',Refunds:'admin/reports/refunds',
  Audit:'admin/audit-logs',Failures:'admin/notifications/failed'
}
const forms:Record<string,string[]>={
  Rooms:['roomNumber','roomTypeId','floor'],Types:['name','description','capacity','basePrice'],
  Maintenance:['roomId','start','end','reason'],Rates:['name','roomTypeId','startDate','endDate','adjustmentType','adjustmentValue','priority'],
  Coupons:['code','discountType','discountValue','minBookingAmount','maxDiscount','usageLimit','perUserLimit','validFrom','validUntil'],
  Staff:['fullName','email','password']
}
export function Operations({warn}:{warn:(s:string)=>void}){
  const [summary,set]=useState<Row>({}),[tab,pick]=useState('Occupancy'),[rows,list]=useState<Row[]>([])
  const [editing,edit]=useState(false),[version,reload]=useState(0)
  useEffect(()=>{
    let live=true
    Promise.all([request<Row>('admin/dashboard/summary'),request<Row[]>(views[tab])])
      .then(([s,r])=>{if(live){set(s);list(r)}}).catch(e=>warn(e.message))
    return()=>{live=false}
  },[tab,version])
  async function save(path:string,body?:Row,method='POST'){
    try{await request(path,method,body);edit(false);reload(v=>v+1)}catch(e){warn(String(e))}
  }
  const cols=Object.keys(rows[0]||{}).filter(k=>!['image','description','version'].includes(k))
  return <>
    <div className="cards">{Object.entries(summary).map(([k,v])=><article className="pad" key={k}><small>{k.replace('_',' ').toUpperCase()}</small>
      <h2>{k==='net_inr'?money(+v):v}</h2></article>)}</div>
    <div className="tabs">{Object.keys(views).map(t=><button key={t} className={tab===t?'solid':''}
      onClick={()=>{list([]);edit(false);pick(t)}}>{t}</button>)}</div>
    <div className="line"><h2>{tab}</h2>{forms[tab]&&<button onClick={()=>edit(!editing)}>{editing?'Close':'+ Add'}</button>}</div>
    {editing&&<form className="editor" onSubmit={e=>{
      e.preventDefault()
      const data:Row={}
      new FormData(e.currentTarget).forEach((v,k)=>{
        data[k]=/^(capacity|floor|priority|usageLimit|perUserLimit)$|Price|Amount|Value|Discount$/.test(k)?Number(v):String(v)
      })
      let path=views[tab].split('?')[0]
      if(tab==='Maintenance'){path='rooms/'+data.roomId+'/maintenance';delete data.roomId}
      if(tab==='Staff')path='users/staff'
      if(tab==='Rates')Object.assign(data,{weekendOnly:false})
      save(path,data)
    }}>{forms[tab].map(k=><label key={k}>{k.replace(/[A-Z]/g,s=>' '+s.toLowerCase())}
        {k.endsWith('Type')?<select name={k}><option>PERCENT</option><option>FIXED</option></select>:
        <input required name={k} type={k==='password'?'password':/^(start|end)/.test(k)?'date':'text'}
          placeholder={k.startsWith('valid')?'2027-01-01T00:00:00+05:30':''}/>}</label>)}
      <button className="solid">Save</button></form>}
    {tab==='Collections'&&rows.map(r=><div className="bar" key={r.month}>{r.month}
      <meter value={Math.max(0,+r.net_inr)} min={0} max={Math.max(1,...rows.map(v=>+v.net_inr))}/>{money(+r.net_inr)}</div>)}
    {!rows.length?<p>No records yet.</p>:<div className="table"><table><thead><tr>{cols.map(c=><th key={c}>{c.replaceAll('_',' ')}</th>)}<th/></tr></thead>
      <tbody>{rows.map((r,i)=><tr key={i}>{cols.map(c=><td key={c}>{String(r[c]??'—')}</td>)}
      <td>{tab==='Rooms'&&<button onClick={()=>save('rooms/'+r.id+'/housekeeping?status=CLEAN',undefined,'PATCH')}>Mark clean</button>}
      {tab==='Maintenance'&&<button onClick={()=>save('maintenance/'+r.id+'/complete')}>Complete</button>}
      {tab==='Failures'&&<button onClick={()=>save('admin/notifications/'+r.id+'/retry')}>Retry</button>}
      {tab==='Staff'&&<button onClick={()=>save('users/'+r.id+'/status?enabled='+!r.enabled,undefined,'PATCH')}>{r.enabled?'Disable':'Enable'}</button>}
      </td></tr>)}</tbody></table></div>}
  </>
}
