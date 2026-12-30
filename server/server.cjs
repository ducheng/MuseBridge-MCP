const http=require('node:http'), crypto=require('node:crypto')
const {WebSocketServer}=require('ws')
const {PHONE_KEY,MCP_KEY}=process.env
if(!PHONE_KEY || !MCP_KEY || PHONE_KEY===MCP_KEY || Math.min(PHONE_KEY.length,MCP_KEY.length)<48) throw Error('missing credentials')
function auth(req,key){
 const a=Buffer.from((req.headers.authorization||'').replace(/^bearer +/i,'Bearer ')), b=Buffer.from('Bearer '+key)
 return a.length===b.length && crypto.timingSafeEqual(a,b)
}
const allowed=new Set(['device.health','phone.screen','phone.open','phone.tap','phone.swipe','phone.type','phone.back','phone.home','phone.key','phone.run','device.guide','camera.capture'])
let phone=null, defs=new Map(), pending=null
function register(tools){
 const fresh=new Map()
 for(const [command,d] of Object.entries(tools)){
  if(!allowed.has(command)||!d||typeof d.description!=='string')continue
  const name=command.replaceAll('.','_')
  fresh.set(name,{command,tool:{name,description:d.description,inputSchema:{type:'object',properties:{...d.required,...d.optional},required:Object.keys(d.required||{})}}})
 }
 defs=fresh
}
function finish(r){
 if(!pending)return
 const {resolve,timer}=pending
 pending=null
 clearTimeout(timer)
 const pic=r.payload?.data_base64
 if(pic)delete r.payload.data_base64
 const content=[{type:'text',text:JSON.stringify(r)}]
 if(pic)content.push({type:'image',data:pic,mimeType:'image/jpeg'})
 resolve({content,isError:r.ok!==true})
}
function call(p){
 const fail=text=>({content:[{type:'text',text}],isError:true})
 if(!phone||phone.readyState!==1)return fail('手机未连接')
 if(pending)return fail('上一条操作尚未完成')
 const entry=defs.get(p?.name)
 if(!entry)return fail('手机没有提供此操作')
 return new Promise(resolve=>{
  const id=crypto.randomUUID()
  pending={id,resolve,timer:setTimeout(()=>finish({ok:false,error:'操作超时，请在手机上检查结果，勿自动重试'}),50000)}
  phone.send(JSON.stringify({id,command:entry.command,params:p.arguments||{}}))
 })
}
const server=http.createServer(async(req,res)=>{
 res.setHeader('Cache-Control','no-store')
 function send(code,obj){
  res.writeHead(code,{'Content-Type':'application/json'})
  res.end(JSON.stringify(obj))
 }
 const origin=req.headers.origin
 if(origin!==undefined){
  if(req.url!=='/mcp'||!['https://muse.ai','https://www.muse.ai'].includes(origin))
   return send(403,{error:'origin_not_allowed'})
  res.setHeader('Access-Control-Allow-Origin',origin)
  res.setHeader('Vary','Origin')
  res.setHeader('Access-Control-Allow-Methods','POST, OPTIONS')
  res.setHeader('Access-Control-Allow-Headers','Authorization, Content-Type, MCP-Protocol-Version, MCP-Session-Id, Last-Event-ID')
  if(req.method==='OPTIONS')return send(204)
 }
 if(!auth(req,req.url==='/phone-status'?PHONE_KEY:MCP_KEY)){
  res.setHeader('WWW-Authenticate','Bearer realm="MuseBridge"')
  const value=req.headers.authorization||''
  const reason=!value?'missing_authorization':/^Bearer +Bearer /i.test(value)?'duplicate_bearer':!/^Bearer /i.test(value)?'expected_bearer':'invalid_token'
  return send(401,{error:reason})
 }
 if(['/status','/phone-status'].includes(req.url))return send(200,{phone:!!phone,tools:defs.size})
 if(req.url!=='/mcp')return send(404)
 if(req.method!=='POST')return send(405)
 try{
  let body=''
  for await(const chunk of req.setEncoding('utf8')){body+=chunk;if(body.length>65536)return send(413)}
  const {method,id,params}=JSON.parse(body)
  if(id===undefined)return send(202)
  const reply=result=>send(200,{jsonrpc:'2.0',id,result})
  if(method==='initialize')return reply({protocolVersion:params?.protocolVersion||'2025-03-26',capabilities:{tools:{}},serverInfo:{name:'musedive',version:'1.0.0'}})
  if(method==='ping')return reply({})
  if(method==='tools/list')return reply({tools:Array.from(defs.values(),v=>v.tool)})
  if(method==='tools/call')return reply(await call(params))
  send(200,{jsonrpc:'2.0',id,error:{code:-32601,message:'Method not found'}})
 }catch{send(400)}
})
const ws=new WebSocketServer({noServer:true,maxPayload:6*1024*1024,perMessageDeflate:false})
server.on('upgrade',(req,socket,head)=>{
 if(req.headers.origin||req.url!=='/phone'||!auth(req,PHONE_KEY))return socket.end('HTTP/1.1 401 Unauthorized\r\n\r\n')
 ws.handleUpgrade(req,socket,head,c=>{
  const old=phone
  finish({ok:false,error:'手机已重连'})
  phone=c
  defs.clear()
  old?.close(4000,'replaced')
  c.on('error',()=>c.terminate())
  c.on('close',()=>{if(c===phone){phone=null;defs.clear();finish({ok:false,error:'手机断开'})}})
  c.on('message',data=>{
   if(c!==phone)return
   try{
    const m=JSON.parse(data)
    if(m.tools)register(m.tools)
    else if(pending&&m.id===pending.id&&m.result)finish(m.result)
   }catch{c.close(1007)}
  })
  c.alive=true
  c.on('pong',()=>c.alive=true)
 })
})
setInterval(()=>{if(phone?.readyState===1){if(!phone.alive)return phone.terminate();phone.alive=false;phone.ping()}},25000)
server.listen(18472,'127.0.0.1')
