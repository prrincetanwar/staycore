import http from 'k6/http';
import { Rate, Trend, Counter } from 'k6/metrics';
import exec from 'k6/execution';
import { randomSeed } from 'k6';

randomSeed(__VU + 713);
const errors = new Rate('unexpected');
const conflicts = new Counter('booking_conflicts');
const wins = new Counter('accepted_holds');
const search = new Trend('search_ms',true);
const writes = new Trend('booking_ms',true);
const base = 'http://nginx/api/v1';
export const options = {
    stages: [
        {duration:'1m',target:10},{duration:'3m',target:50},
        {duration:'3m',target:100},{duration:'3m',target:200},{duration:'1m',target:0}
    ],
    thresholds: {unexpected:['rate<0.01'],search_ms:['p(95)<200'],booking_ms:['p(95)<500']},
    summaryTrendStats:['avg','p(95)','p(99)']
};
function day(i) {return new Date(Date.now()+i*86400000).toISOString().slice(0,10);}
export function setup() {
    const login=http.post(base+'/auth/login',JSON.stringify({email:'guest@stay.test',password:'DemoHotel!2027'}),
        {headers:{'Content-Type':'application/json'}});
    const rooms=http.get(base+'/rooms?size=100').json();
    if(login.status!==200 || rooms.length!==100)throw Error('Missing fixtures');
    return {token:login.json('accessToken'),rooms:rooms.map(r=>r.id)};
}
const codes=[0,200,201,202,204,400,401,403,404,408,409,422,429,499,500,502,503,504,'other'];
const counts={};
for(const name of ['search','detail','hold','history','attempt']){
  counts[name]={};
  for(const code of codes)counts[name][code]=new Counter('response_'+name+'_'+code);
}
const seen={};
function record(route,x){
    const status=x.status || 0;
    (counts[route][status]||counts[route].other).add(1);
    if(status>=200 && status<300)return;
    let code='unknown';
    try{code=x.json('errorCode')||'unknown';}catch(e){}
    if(route==='hold'&&status===409&&code==='ROOM_UNAVAILABLE')return;
    const key=route+' '+status+' '+String(code).replace(/[^A-Z_0-9]/g,'').slice(0,60);
    if(!seen[key]){
        seen[key]=true;
        console.warn('sample '+key+' at second '+Math.floor(exec.instance.currentTestRunDuration/1000));
    }
}
let pending=[];
export default function(data) {
    const r=Math.random(), n=exec.scenario.iterationInTest;
    const room=data.rooms[Math.floor(Math.random()*100)], d=2+Math.floor(Math.random()*355);
    const headers={Authorization:'Bearer '+data.token,'Content-Type':'application/json','Idempotency-Key':'k6-'+n};
    let route;
    const args=name=>{route=name;return {headers,tags:{name}};};
    let x;
    if(r<0.55){
        const start=2+(n%20);
        x=http.get(base+'/rooms/availability?guests=2&checkIn='+day(start)+'&checkOut='+day(start+1),args('search'));
        search.add(x.timings.duration);
    }else if(r<0.75)x=http.get(base+'/rooms/'+room,args('detail'));
    else if(r<0.85){
        x=http.post(base+'/bookings',JSON.stringify({roomId:room,guests:2,checkIn:day(d),checkOut:day(d+1)}),args('hold'));
        writes.add(x.timings.duration);
        record(route,x);
        if(x.status===409 && (x.body||'').includes('ROOM_UNAVAILABLE')){
            conflicts.add(1); errors.add(false);return;
        }
        if(x.status===201){wins.add(1);pending.push(x.json('id'));}
    }else if(r<0.95||!pending.length)x=http.get(base+'/bookings/me',args('history'));
    else x=http.post(base+'/bookings/'+pending.pop()+'/payments','{}',args('attempt'));
    if(route!=='hold')record(route,x);
    errors.add(x.status<200||x.status>=300);
}
export function handleSummary(data){
    const m=k=>data.metrics[k]?.values||{};
    const result={requests_per_second:m('http_reqs').rate,p95_ms:m('http_req_duration')['p(95)'],
        p99_ms:m('http_req_duration')['p(99)'],unexpected_rate:m('unexpected').rate,
        conflicts:m('booking_conflicts').count||0,accepted:m('accepted_holds').count||0,
        search_p95_ms:m('search_ms')['p(95)'],booking_p95_ms:m('booking_ms')['p(95)']};
    result.responses={};
    for(const name of Object.keys(data.metrics)){
        if(name.startsWith('response_')&&m(name).count)result.responses[name]=m(name).count;
    }
    return {stdout:JSON.stringify(result,null,2)+'\n'};
}
