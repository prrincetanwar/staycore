import {createServer} from 'vite'
import {createElement} from 'react'
import {renderToStaticMarkup} from 'react-dom/server'
import assert from 'node:assert/strict'
const vite=await createServer({server:{middlewareMode:true,ws:false,hmr:false,watch:null},optimizeDeps:{noDiscovery:true}})
try{
  const {App}=await vite.ssrLoadModule('/src/main.tsx')
  const fixture={id:'demo',name:'Deluxe',room_number:'201',capacity:3,average_price:3500,amenities:'AC,WiFi'}
  const html=renderToStaticMarkup(createElement(App,{initialRooms:[fixture]}))
  for(const value of ['Deluxe','201','3,500','AC · WiFi','Sign in','Search rooms'])assert.ok(html.includes(value),value)
  assert.ok(!html.includes('Management'))
  assert.ok(renderToStaticMarkup(createElement(App,{})).includes('Choose your dates'))
  console.log('Room fixture and empty search render passed')
}finally{await vite.close()}
