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
export const headers=()=>({Authorization:'Bearer '+token})
export async function api<T>(path:string, body?:object): Promise<T> {
  const res=await fetch('/api/v1/'+path,{headers:{...headers(),'Content-Type':'application/json'},
    signal:AbortSignal.timeout(body?18000:9000),method:body?'POST':'GET',body:body?JSON.stringify(body):undefined})
  if(res.status===401 && path!=='pair') window.dispatchEvent(new Event('revoked'))
  const message=await res.json()
  if(!res.ok) throw new Error(message.error||'Request failed')
  return message.data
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
      const response=await fetch('/api/v1/events',{headers:headers(),signal:stop.signal})
      if(response.status===401) { window.dispatchEvent(new Event('revoked')); return }
      if(!response.ok || !response.body) throw Error()
      const reader=response.body.pipeThrough(new TextDecoderStream()).getReader()
      let buffer=''
      while(!signal.aborted){
        const packet=await reader.read()
        if(packet.done) break
        const {rest,snapshots}=frames(buffer+packet.value)
        buffer=rest
        for(const s of snapshots){
          clearTimeout(timer)
          timer=setTimeout(end,9000)
          if(!signal.aborted) update(s,'Live')
        }
      }
    }catch {
      if(!signal.aborted){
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
