export type Session = {accessToken:string,role:'GUEST'|'RECEPTIONIST'|'ADMIN',id:string}
export type Room = {id:string,name:string,room_number:string,description:string,capacity:number,
  average_price:number,stay_total:number,image?:string,amenities:string,room_type_id:string,version:number}
export type Stay = {id:string,room_number:string,booking_reference:string,status:string,
  start_date:string,end_date:string,total_amount:number,hold_expires_at?:string}
export type Quote = {subtotal:number,discount:number,tax:number,total:number}
export type User = {full_name:string,email:string,phone?:string}
export type Row = Record<string,string|number>
let session:Session|null=null
let refreshing:Promise<Session>|undefined
export function setSession(s:Session|null){
  session=s
  window.dispatchEvent(new CustomEvent('session',{detail:s}))
}
export function refresh(){
  return refreshing ??= request<Session>('auth/refresh','POST',undefined,undefined,false)
    .then(s=>{setSession(s);return s}).catch(e=>{setSession(null);throw e}).finally(()=>refreshing=undefined)
}
export async function request<T>(path:string,method='GET',body?:unknown,key?:string,retry=true):Promise<T>{
  const headers:Record<string,string>={'X-StayCore':'web'}
  if(session&&!path.startsWith('auth/'))headers.Authorization='Bearer '+session.accessToken
  if(body!==undefined)headers['Content-Type']='application/json'
  if(key)headers['Idempotency-Key']=key
  const options={method,headers,body:JSON.stringify(body)}
  // A retry after a lost response must reuse the same intent key.
  const send=()=>fetch('/api/v1/'+path,options)
  const res=await send().catch(e=>{if(key)return send();throw e})
  if(res.status===401&&session&&retry&&!path.startsWith('auth/')){
    await refresh()
    return request<T>(path,method,body,key,false)
  }
  if(!res.ok){
    const err=await res.json().catch(()=>({}))
    throw Error((err.errorCode||err.detail||('Request failed ('+res.status+')')).replaceAll('_',' '))
  }
  if(res.headers.get('content-type')?.includes('application/pdf'))return await res.blob() as T
  const text=await res.text()
  return (text?JSON.parse(text):undefined) as T
}
export const money=(n:number)=>new Intl.NumberFormat('en-IN',{style:'currency',currency:'INR',maximumFractionDigits:2,minimumFractionDigits:0}).format(n)
export const day=(offset:number)=>new Date(Date.now()+19800000+offset*86400000).toISOString().slice(0,10)
