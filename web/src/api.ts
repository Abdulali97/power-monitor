export type Point = {
  ts:number; source:string; inputV:number|null; outputV:number|null; outputA:number|null;
  bankV:number|null; temperatureC:number|null; apparentVA:number|null; loadPct:number|null;
  battery:boolean|null; quality:string; raw:string
}
export type Metric = Exclude<keyof Point,'ts'|'source'|'quality'|'battery'|'raw'>
export type Reading = {ts:number;raw:string;fields:Record<string,number|string|null>;quality:Record<string,string>}
export type Snapshot = {
  power: Point|null; timestamp:number; source:string; stale:boolean; mode:string;
  staleCommands:string[]; alarms:string[]; readings:Record<string,Reading>;
  capabilities:Record<string,{validated:boolean;description:string;discovery:string}>;
  device:Record<string,unknown>; health:{connected:boolean;message:string;successes:number;
  failures:number;latencyMs:number;descriptor:string;lastError:string|null;storageError:boolean}
}
export type EventRow={ts:number;type:string;message:string;durationMs:number|null}
export type Session={token:string;expires:number;developer:boolean}
export type Stats={minimum:number|null;maximum:number|null;average:number|null;count:number}

let token=''
export const setToken=(value:string)=>{token=value}
export const normalizeCode=(text:string)=>text.toUpperCase().replace(/[\s-]/g,'')
export const validCode=(code:string)=>/^[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{12}$/.test(code)

async function request(path:string, body?:object, signal=AbortSignal.timeout(body?18000:9000), credential=token){
  const headers=new Headers()
  if(credential && path!=='pair') headers.set('Authorization','Bearer '+credential)
  if(body) headers.set('Content-Type','application/json')
  const res=await fetch('/api/v1/'+path,{headers,signal,method:body?'POST':'GET',body:body?JSON.stringify(body):undefined})
  // A viewer request may still be in flight after a developer signs in.
  if(res.status===401 && path!=='pair' && credential===token) window.dispatchEvent(new Event('revoked'))
  return res
}
export function signOut(credential=token){
  // Forget the token locally even if the gateway is no longer reachable.
  void request('logout',{},undefined,credential).catch(()=>{})
  if(credential===token) setToken('')
}
export async function api<T>(path:string, body?:object): Promise<T> {
  const res=await request(path,body)
  const message=await res.json()
  if(!res.ok) throw new Error(message.error||'Request failed')
  return message.data
}
export async function csv(path:string){
  const res=await request(path+'&format=csv')
  if(!res.ok) throw new Error('Export failed')
  return res.text()
}
export function explainError(error:unknown) {
  if(error instanceof TypeError || error instanceof Error && error.name==='TimeoutError')
    return 'Can’t reach the phone. Check the network and the full HTTPS address in Settings.'
  if(error instanceof Error && error.message==='Invalid or expired code')
    return 'That code is invalid or has expired. Enter the current code on the phone.'
  return error instanceof Error?error.message:'Request failed. Try again.'
}
export const fmt=(v:unknown,d=1)=>typeof v==='number' && Number.isFinite(v)?v.toFixed(d):'—'
export const time=(ts?:number)=>ts?new Date(ts).toLocaleTimeString('en-GB'):'—'
export const date=(ts:number)=>new Date(ts).toLocaleString('en-GB',{day:'numeric',month:'short',hour:'2-digit',minute:'2-digit',second:'2-digit'})
export function download(name:string,value:unknown){
  const link=document.createElement('a')
  link.href=URL.createObjectURL(new Blob([typeof value==='string'?value:JSON.stringify(value,null,2)]))
  link.download=name
  link.click()
  setTimeout(()=>URL.revokeObjectURL(link.href),1000)
}
export function frames(chunk:string) {
  const data=chunk.split('\n\n')
  const rest=data.pop()!
  return {rest, snapshots:data.filter(x=>x.startsWith('data: ')).map(x=>JSON.parse(x.slice(6)) as Snapshot)}
}
export async function live(signal:AbortSignal, update:(value:Snapshot,mode:string)=>void,offline:()=>void) {
  while(!signal.aborted) {
    const stop=new AbortController()
    const end=()=>stop.abort()
    signal.addEventListener('abort',end)
    let timer=setTimeout(end,9000)
    try {
      const response=await request('events',undefined,stop.signal)
      if(response.status===401) return
      if(!response.ok || !response.body) throw Error()
      const reader=response.body.pipeThrough(new TextDecoderStream()).getReader()
      let buffer=''
      let received=false
      while(!signal.aborted){
        const packet=await reader.read()
        if(packet.done) {
          // A healthy stream closes after four minutes. Back off on empty replies.
          if(!received) throw Error()
          break
        }
        const {rest,snapshots}=frames(buffer+packet.value)
        buffer=rest
        for(const s of snapshots){
          received=true
          clearTimeout(timer)
          timer=setTimeout(end,9000)
          if(!signal.aborted) update(s,'Live')
        }
      }
    }catch {
      if(!signal.aborted){
        clearTimeout(timer)
        end()
        offline()
        try {
          const s=await api<Snapshot>('all')
          if(!signal.aborted) update(s,'Polling')
        } catch { /* keep last sample explicitly stale */ }
        await new Promise(resolve=>setTimeout(resolve,3500))
      }
    }finally{clearTimeout(timer);signal.removeEventListener('abort',end);end()}
  }
}
