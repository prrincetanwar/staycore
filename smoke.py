"""Development-only smoke test through Nginx. Creates and cancels a demo reservation."""
import json
import urllib.request
import urllib.parse
import urllib.error
import datetime as dt
import uuid
import random

BASE = 'http://127.0.0.1:8080/api/v1/'
token = None

def send(path, body=None, key=None, status=200):
    headers = {'Content-Type': 'application/json'}
    if token:
        headers['Authorization'] = 'Bearer ' + token
    if key:
        headers['Idempotency-Key'] = key
    req = urllib.request.Request(BASE + path, None if body is None else json.dumps(body).encode(), headers)
    try:
        res = urllib.request.urlopen(req, timeout=20)
    except urllib.error.HTTPError as exc:
        res = exc
    with res:
        data = res.read()
        assert res.status == status, (path, res.status, data[:500])
        print(res.status, path)
        return json.loads(data) if data else None

def unique():
    return str(uuid.uuid4())

token = send('auth/login', {'email':'guest@stay.test','password':'DemoHotel!2027'})['accessToken']
send('users', status=403)
start = dt.date.today() + dt.timedelta(days=random.randint(5, 300))
dates = dict(checkIn=str(start),checkOut=str(start+dt.timedelta(days=1)),guests=2)
rooms = send('rooms/availability?' + urllib.parse.urlencode(dates))
body = dict(dates,roomId=random.choice(rooms)['id'])
body['expectedTotal'] = send('bookings/quote', body)['total']
key = unique()
b = send('bookings',body,key,201)
assert b['id'] == send('bookings',body,key,201)['id']
assert send('bookings',body,unique(),409)['errorCode'] == 'ROOM_UNAVAILABLE'
path = 'bookings/' + b['id']
p = send(path+'/payments',{},unique(),201)
send('mock-payments/'+p['id']+'/simulate',{})
assert send(path)['status'] == 'CONFIRMED'
assert send(path+'/cancel',{},unique())['status'] == 'CANCELLED'
print('Smoke test passed')
