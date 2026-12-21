import {useEffect,useState,type FormEvent,type ReactNode} from 'react'
import {createRoot} from 'react-dom/client'
import {day,money,refresh,request,setSession,type Session,type Room,type Stay,type Quote,type Row,type User} from './api'
import {Operations} from './operations'
import './style.css'

function Clock({until}:{until:string}){
  const [now,tick]=useState(Date.now())
  useEffect(()=>{const timer=setInterval(()=>tick(Date.now()),1000);return()=>clearInterval(timer)},[])
  const seconds=Math.max(0,Math.floor((Date.parse(until)-now)/1000))
  return <strong>{seconds?'Held for '+Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0'):'Hold expired'}</strong>
}
function Art({room:r}:{room:Room}){
  return r.image?<img className="art" src={r.image} alt={r.name}/>:<div aria-hidden className={'art '+r.name}>
    <i className="window"/><i className="light"/><i className="bed"/><i className="rug"/></div>
}
function Modal({close,children}:{close:()=>void,children:ReactNode}){
  return <div className="overlay" onClick={close}><section role="dialog" aria-modal="true" onClick={e=>e.stopPropagation()}>
    <button className="close" aria-label="Close" onClick={close}>×</button>{children}</section></div>
}

export function App({initialRooms=[]}:{initialRooms?:Room[]}){
  const [user,login]=useState<Session|null>(null), [page,go]=useState('Rooms')
  const [access,sign]=useState(''), [error,warn]=useState(''), [busy,wait]=useState(false)
  const [rooms,show]=useState<Room[]>(initialRooms), [stays,list]=useState<Stay[]>([])
  const [selected,pick]=useState<Room>(), [quote,price]=useState<Quote>(), [coupon,code]=useState('')
  const [profile,personal]=useState<User>(),[inbox,mail]=useState<Row[]>([])
  const [params,filter]=useState({checkIn:day(1),checkOut:day(3),guests:'2',maxPrice:'',amenities:'',roomTypeId:''})
  const [types,setTypes]=useState<{id:string,name:string}[]>([])
  const [index,position]=useState(0),[guest,onBehalf]=useState(''),[refetch,reload]=useState(0)
  const [guests,showGuests]=useState<Row[]>([])
  const [attempt,setAttempt]=useState<{id:string,amount:number}>()
  const [dialog,setDialog]=useState<ReactNode>()
  const staff=user&&user.role!=='GUEST'
  const uuid=()=>crypto.randomUUID()
  const fields={checkIn:params.checkIn,checkOut:params.checkOut,guests:+params.guests,roomId:selected?.id,coupon}
  const booking=(id:string)=>'bookings/'+id
  async function run(work:()=>Promise<void>){
    if(busy)return
    wait(true);warn('')
    try{await work()}catch(e){warn(e instanceof Error?e.message:'Please retry')}finally{wait(false)}
  }
  async function find(i:number){
    let query=new URLSearchParams({page:String(i),size:'8'})
    Object.entries(params).forEach(([k,v])=>{if(v)query.set(k,v)})
    show(await request<Room[]>('rooms/availability?'+query));position(i)
  }
  useEffect(()=>{
    const sync=(e:Event)=>login((e as CustomEvent).detail)
    window.addEventListener('session',sync)
    refresh().catch(()=>{})
    request<{id:string,name:string}[]>('room-types').then(setTypes).catch(()=>{})
    return()=>window.removeEventListener('session',sync)
  },[])
  useEffect(()=>{
    if(page==='Rooms'){show([]);run(()=>find(0))}
    else if(page==='Reservations'||page==='Front desk'){
      list([])
      run(async()=>list(await request<Stay[]>((page==='Reservations'?'bookings/me':'bookings')+'?size=50&page='+index)))
    }else if(page==='Account'){
      run(async()=>{personal(await request<User>('users/me'));mail(await request<Row[]>('notifications/me'))})
    }
  },[page,refetch])
  function nav(p:string){position(0);go(p);warn('');pick(undefined);onBehalf('');reload(x=>x+1)}
  function authenticate(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    const data=Object.fromEntries(new FormData(e.currentTarget))
    run(async()=>{
      if(access==='Register')await request('auth/register','POST',data)
      loginAndClose(await request<Session>('auth/login','POST',{email:data.email,password:data.password}))
    })
  }
  function loginAndClose(s:Session){setSession(s);sign('')}
  async function reserve(){
    if(!user){sign('Sign in');return}
    if(!quote){price(await request<Quote>('bookings/quote','POST',fields));return}
    await request(guest?'bookings/on-behalf?guestId='+encodeURIComponent(guest):'bookings','POST',{...fields,expectedTotal:quote.total},uuid())
    nav(guest?'Front desk':'Reservations')
  }
  async function pay(s:Stay){
    const prev=await request<{id:string,status:string,amount:number}[]>(booking(s.id)+'/payments')
    setAttempt(prev.find(p=>p.status==='CREATED')??await request(booking(s.id)+'/payments','POST',undefined,uuid()))
  }
  async function action(s:Stay,path:string,data?:unknown){
    await request(booking(s.id)+'/'+path,'POST',data,uuid());reload(x=>x+1)
  }
  async function invoice(s:Stay){
    const inv=await request<{id:string}[]>(booking(s.id)+'/invoices')
    if(!inv.length)throw Error('Invoice is being prepared. Try again shortly.')
    const url=URL.createObjectURL(await request<Blob>('invoices/'+inv[0].id+'/pdf'))
    const a=document.createElement('a');a.href=url;a.download=s.booking_reference+'.pdf';a.click()
    setTimeout(()=>URL.revokeObjectURL(url),5000)
  }
  const tabs=['Rooms',...(user?['Reservations','Account']:[]),...(staff?['Front desk']:[]),...(user?.role==='ADMIN'?['Management']:[])]
  return <>
    <header><nav><b className="brand"><i>✳</i> StayCore</b>
      <div>{tabs.map(t=><button key={t} className={page===t?'current':''} onClick={()=>nav(t)}>{t}</button>)}</div>
      {user?<button onClick={()=>run(async()=>{await request('auth/logout','POST').catch(()=>{});setSession(null);personal(undefined);mail([]);nav('Rooms')})}>Sign out</button>:
        <button className="solid" onClick={()=>sign('Sign in')}>Sign in ↗</button>}</nav></header>
    {error&&<button role="alert" onClick={()=>warn('')}>{error}　×</button>}
    <main aria-busy={busy}>
      <small>STAYCORE　 /　 {page.toUpperCase()}</small>
      <h1>{page==='Rooms'?'Find your stay.':page}</h1>
      {page==='Front desk'&&<form className="search" onSubmit={e=>{
        e.preventDefault()
        const email=String(new FormData(e.currentTarget).get('email'))
        run(async()=>showGuests(await request<Row[]>('users/guests/search?email='+encodeURIComponent(email))))
      }}><label>Find guest by email<input required name="email"/></label><button>Find</button>
        {guests.map(g=><button type="button" key={g.id} onClick={()=>{nav('Rooms');onBehalf(String(g.id));showGuests([])}}>Book for {g.email}</button>)}
        <button type="button" onClick={()=>run(async()=>{
          const promptNumber=prompt('Room number')
          const found=await request<Room[]>('rooms?size=100')
          const room=found.find(r=>r.room_number===promptNumber)
          if(!room)throw Error('Room not found')
          await request('rooms/'+room.id+'/housekeeping?status=CLEAN','PATCH')
          setDialog(<h2>Room marked clean</h2>)
        })}>Mark room clean</button></form>}
      {page==='Rooms'&&<>
        <form className="search" onSubmit={e=>{e.preventDefault();run(()=>find(0))}}>
          {(['checkIn','checkOut','guests','maxPrice'] as const).map((k,i)=>
            <label key={k}>{['Check in','Check out','Guests','Max ₹ / night'][i]}
              <input type={i<2?'date':'number'} min={i===0?day(0):i===1?params.checkIn:1} required={i<3} placeholder="Any" value={params[k]}
                onChange={e=>{filter({...params,[k]:e.target.value});show([])}}/></label>)}
          <label>Room type<select value={params.roomTypeId} onChange={e=>{filter({...params,roomTypeId:e.target.value});show([])}}>
            <option value="">All rooms</option>{types.map(t=><option key={t.id} value={t.id}>{t.name}</option>)}</select></label>
          <label>Amenity<select value={params.amenities} onChange={e=>{filter({...params,amenities:e.target.value});show([])}}>
            <option value="">Any</option><option>WiFi</option><option>Breakfast</option><option>AC</option></select></label>
          <button className="solid" disabled={busy}>Search rooms →</button>
        </form>
        <div className="line"><h2>Available rooms</h2><span>Prices before tax　·　INR</span></div>
        <div className="cards">{rooms.map(r=><article key={r.id}>
          <Art room={r}/><div className="pad"><div className="line"><h3>{r.name}</h3><small>№ {r.room_number}</small></div>
          <p>Up to {r.capacity} guests　·　{r.amenities?.replaceAll(',',' · ')}</p>
          <div className="line"><span><b>{money(r.average_price)}</b> / night</span>
          <button onClick={()=>{pick(r);price(undefined);code('')}}>View →</button></div></div></article>)}</div>
        {!rooms.length&&<p>{busy?'Checking availability…':'Choose your dates and search. If no rooms match, try a different date or price.'}</p>}
        <div className="pager">{index>0&&<button onClick={()=>run(()=>find(index-1))}>← Previous</button>}
        {rooms.length===8&&<button onClick={()=>run(()=>find(index+1))}>Next rooms →</button>}</div>
      </>}
      {selected&&<Modal close={()=>pick(undefined)}><small>ROOM {selected.room_number}</small><h2>{selected.name}</h2>
        <p>{selected.description}</p><p>{params.checkIn} → {params.checkOut} · {params.guests} guests</p>
        <label>Coupon<input value={coupon} placeholder="Optional" onChange={e=>{code(e.target.value);price(undefined)}}/></label>
        {staff&&<label>Guest ID for staff booking<input value={guest} onChange={e=>onBehalf(e.target.value)} placeholder="Leave empty for yourself"/></label>}
        {quote?<><p>Stay {money(quote.subtotal)} · Savings {money(quote.discount)} · Tax {money(quote.tax)}</p><h3>Total {money(quote.total)}</h3></>:<p>Room subtotal {money(selected.stay_total)}</p>}
        <button className="solid" disabled={busy} onClick={()=>run(reserve)}>{!user?'Sign in to reserve':quote?'Hold room for checkout':'Check final price'}</button>
      </Modal>}
      {access&&<Modal close={()=>sign('')}><h2>{access}</h2><form onSubmit={authenticate}>
        {access==='Register'&&<label>Name<input required name="fullName"/></label>}
        <label>Email<input name="email" type="email" required/></label>
        <label>Password<input type="password" name="password" required minLength={10} maxLength={72}/></label>
        <button className="solid" disabled={busy}>{access}</button>
        <button type="button" onClick={()=>sign(access==='Register'?'Sign in':'Register')}>{access==='Register'?'Sign in':'Create account'}</button>
      </form></Modal>}
      {['Reservations','Front desk'].includes(page)&&<>
        {!stays.length&&<p>{busy?'Loading…':'No reservations on this page.'}</p>}
        {stays.map(s=><article className="row" key={s.id}><div><small>{s.booking_reference} · {s.status}</small>
          <h3>Room {s.room_number}　{money(s.total_amount)}</h3>{s.start_date} → {s.end_date}
          {s.hold_expires_at&&<Clock until={s.hold_expires_at}/>}</div>
          <div className="actions">
          {['PENDING','CHECKED_IN'].includes(s.status)&&<button className="solid" onClick={()=>run(()=>pay(s))}>Pay balance</button>}
          {['PENDING','CONFIRMED'].includes(s.status)&&<button onClick={()=>run(async()=>{
            const p=await request<{refund:number}>(booking(s.id)+'/cancellation-preview')
            if(confirm('Cancel this stay? Estimated refund '+money(p.refund)))await action(s,'cancel')
          })}>Cancel</button>}
          {staff&&s.status==='CONFIRMED'&&<button onClick={()=>run(()=>action(s,'check-in'))}>Check in</button>}
          {staff&&s.status==='CHECKED_IN'&&<>
            <button onClick={()=>run(async()=>{
              const description=prompt('Service name');if(!description)return
              const unitPrice=Number(prompt('Price in INR'));if(unitPrice>0)await action(s,'charges',{description,unitPrice,category:'SERVICE',quantity:1,taxRate:0})
            })}>Add charge</button><button onClick={()=>run(()=>action(s,'check-out'))}>Check out</button></>}
          {s.status==='CHECKED_OUT'&&<button onClick={()=>run(()=>invoice(s))}>Invoice PDF</button>}
          <button onClick={()=>run(async()=>{
            const b=await request<Row>(booking(s.id)+'/bill')
            const payments=await request<Row[]>(booking(s.id)+'/payments')
            setDialog(<><h2>Room {s.room_number}</h2><p>Stay {money(+b.total_amount)} · Extras {money(+b.extras)}</p>
              {s.status!=='CANCELLED'&&<h3>Balance {money(+b.balance)}</h3>}{payments.map(p=><p key={p.id}>{p.status} · {money(+p.amount)}</p>)}</>)
          })}>Details</button></div></article>)}
          <div className="pager">{index>0&&<button onClick={()=>{position(index-1);reload(x=>x+1)}}>Previous</button>}
          {stays.length===50&&<button onClick={()=>{position(index+1);reload(x=>x+1)}}>Next</button>}</div>
      </>}
      {attempt&&<Modal close={()=>setAttempt(undefined)}><small>MOCK GATEWAY</small><h2>{money(attempt.amount)}</h2>
        <p>No real money will move.</p>{[true,false].map(success=><button key={String(success)} className={success?'solid':''}
          onClick={()=>run(async()=>{await request('mock-payments/'+attempt.id+'/simulate?success='+success,'POST');setAttempt(undefined);reload(x=>x+1)})}>
          {success?'Simulate success':'Simulate failure'}</button>)}</Modal>}
      {dialog&&<Modal close={()=>setDialog(undefined)}>{dialog}</Modal>}
      {page==='Management'&&user?.role==='ADMIN'&&<Operations warn={warn}/>}
      {page==='Account'&&profile&&<><form className="search" onSubmit={e=>{
        e.preventDefault();const data=Object.fromEntries(new FormData(e.currentTarget))
        run(async()=>{personal(await request<User>('users/me','PATCH',data));setDialog(<h2>Profile saved</h2>)})
      }}><label>Name<input required name="fullName" defaultValue={profile.full_name}/></label>
        <label>Phone<input name="phone" defaultValue={profile.phone}/></label><button className="solid">Save profile</button></form>
        <h2>Messages</h2>{inbox.map(r=><article className="pad" key={r.id}><b>{r.subject}</b><p>{r.body}</p></article>)}</>}
    </main></>
}
if(typeof document!=='undefined') createRoot(document.getElementById('root')!).render(<App/>)
