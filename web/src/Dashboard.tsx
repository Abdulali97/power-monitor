import {useEffect,useState} from 'react'
import {Activity,ArrowDownLeft,ArrowUpRight,ArrowRight,BatteryMedium,CheckCircle2,Clock3,Download,Info,TriangleAlert,Thermometer,PlugZap,RadioTower,ShieldCheck,Zap} from 'lucide-react'
import {api,csv,date,download,fmt,time,type EventRow,type Metric,type Point,type Snapshot,type Stats} from './api'
import {Flow} from './Flow'
import {Chart,metrics} from './Charts'

const ranges:Record<string,number>={'15m':900000,'1h':3600000,'24h':86400000,'7d':604800000,'All':0}
const since=(range:string)=>ranges[range]?Date.now()-ranges[range]:0
export function useLoad<T>(initial:T,load:()=>Promise<T>,deps:unknown[]){
  const [data,set]=useState(initial)
  const [error,fail]=useState('')
  useEffect(()=>{
    let active=true
    let timer:number|undefined
    let failures=0
    // Retry a dropped request promptly. Persistent failures return to the
    // normal cadence, with only one pending request for this query.
    async function refresh(){
      try {
        const result=await load()
        if(!active) return
        set(result)
        fail('')
        failures=0
      }catch{
        if(!active) return
        failures++
        fail('History unavailable · retrying')
      }
      timer=window.setTimeout(refresh,failures===1?2000:14000)
    }
    set(initial)
    fail('')
    void refresh()
    return ()=>{active=false;window.clearTimeout(timer)}
  },deps)
  return {data,error}
}
export function Detail({items}:{items:Record<string,unknown>}){
  return <dl>{Object.entries(items).map(([k,v])=><div key={k}><dt>{k}</dt><dd>{String(v??'—')}</dd></div>)}</dl>
}
function BatteryPanel({s,open}:{s:Snapshot;open?:()=>void}){
  const q=s.readings.QBV
  const stale=s.stale || s.staleCommands.includes('QBV')
  return <section className="panel battery">
    <div className="row"><h2>Battery bank</h2><BatteryMedium className="mint" size={25}/></div>
    <div className="big">{fmt(s.power?.bankV)}<small> V</small></div>
    <p>24 V nominal <span className="sep">/</span> 432 Wh</p>
    <div className="batterydata grid grid-cols-2">
      <div><p>Charge</p><strong>{fmt(q?.fields.chargePct,0)}<small> %</small></strong></div>
      <div><p>Runtime</p><strong>{fmt(q?.fields.runtimeMin,0)}<small> min</small></strong></div>
    </div>
    <div className="caution flex items-center gap-2"><Info size={15}/>{stale?'Stale · ':''}Unreliable firmware estimates</div>
    {open&&<button className="link" onClick={open}>Battery details <ArrowRight size={15}/></button>}
  </section>
}
function Range({value,onChange}:{value:string;onChange:(r:string)=>void}){
  return <div role="group" aria-label="Time range" className="selectbar">{Object.keys(ranges).map(r=><button key={r} aria-pressed={value===r} className={value===r?'active':''} onClick={()=>onChange(r)}>{r}</button>)}</div>
}
export function Warnings({s}:{s:Snapshot}){
  const ready=!s.stale && s.readings.QWS && !s.staleCommands.includes('QWS')
  return <>
    {!ready&&<div className="alert">Warning status unavailable</div>}
    {s.health.storageError&&<div className="alert">Phone storage error · samples may be missing</div>}
    {s.alarms.map(text=><div className="alert" key={text}><TriangleAlert size={17}/>{text}</div>)}
  </>
}
function useSeries(range:string,source:string) {
  return useLoad<Point[]>([],()=>api('history?series=1&limit=480&since='+since(range)+'&source='+source),[range,source])
}
export function Overview({s,light,go}:{s:Snapshot;light:boolean;go:(v:string)=>void}){
  const [range,choose]=useState('15m')
  const {data,error}=useSeries(range,s.source)
  const p=s.power
  const [fresh,update]=useState<Point[]>([])
  useEffect(()=>{ if(p) update(last=>last.at(-1)?.ts===p.ts?last:[...last.slice(-12),p]) },[p?.ts])
  const rows=[...data,...fresh.filter(point=>point.ts>(data.at(-1)?.ts||0))]
  const values: [Metric,typeof Activity][]=[['inputV',ArrowDownLeft],['outputV',ArrowUpRight],['outputA',Activity],['temperatureC',Thermometer]]
  const q=s.readings[p?.quality.startsWith('Q1')?'Q1':'QGS']
  return <>
    <Warnings s={s}/>
    <div className="heroGrid">
      <section className="panel hero">
        <div className="row"><h2>Power flow</h2><span className={'badge '+(s.stale?'muted':p?.battery?'warn':'')}><i/>{s.stale?'Unavailable':s.mode}</span></div>
        <Flow p={p} valid={!s.stale}/>
        <div className="heroBottom row"><span><Zap size={16}/>Apparent power <b>{fmt(p?.apparentVA)} VA</b></span><span>Derived from output</span></div>
      </section>
      <BatteryPanel s={s} open={()=>go('Battery')}/>
    </div>
    <div className="metricGrid">{values.map(([key,Icon])=>{
      const [label,unit,color]=metrics[key]
      return <section className="panel metric" key={key}>
        <div className="flex gap-2 items-center"><Icon size={17} color={color}/>{label}</div>
        <div className="row"><strong>{fmt(p?.[key])}<small> {unit}</small></strong><Chart rows={rows.slice(-38)} fields={[key]} mini/></div>
      </section>
    })}</div>
    <div className="heroGrid bottomGrid">
      <section className="panel">
        <div className="row wrap"><h2>Voltage history</h2><Range value={range} onChange={choose}/></div>
        <div className="legend"><span><i/>Input</span><span><i/>Output</span></div>
        {error&&<p className="caution">{error}</p>}
        {rows.length?<Chart rows={rows} fields={['inputV','outputV']} light={light}/>:<p className="empty">Waiting for samples</p>}
      </section>
      <section className="panel">
        <div className="row"><h2>System status</h2><ShieldCheck size={20} className="mint"/></div>
        <Detail items={{'Input frequency':fmt(q?.fields.inputHz)+' Hz','Output frequency':fmt(q?.fields.outputHz)+' Hz',
          'Load':fmt(p?.loadPct,0)+' %','UPS warnings':s.stale||!s.readings.QWS||s.staleCommands.includes('QWS')?'Unknown':s.alarms.length||'None',
          'Communication':s.stale?'Last reading stale':s.health.connected?'Connected':s.health.message}}/>
        <button className="link" onClick={()=>go('Device')}>Device details <ArrowRight size={15}/></button>
      </section>
    </div>
  </>
}
export function Timeline({s,light,battery=false}:{s:Snapshot;light:boolean;battery?:boolean}){
  const [metric,setMetric]=useState<Metric>(battery?'bankV':'inputV')
  const [range,choose]=useState('1h')
  const [source,select]=useState(s.source)
  const [error,fail]=useState('')
  const [saving,pending]=useState(false)
  const {data:rows,error:missing}=useSeries(range,source)
  const stats=useLoad<Stats|null>(null,()=>api('statistics?since='+since(range)+'&source='+source+'&metric='+metric),[range,metric,source])
  const events=useLoad<EventRow[]>([],()=>api('outages?since='+since(range)+'&source='+source),[source,range])
  const [label,unit]=metrics[metric]
  async function save(format:'csv'|'json'){
    fail('');pending(true)
    const path='history?limit=2000&since='+since(range)+'&source='+source
    try{
      download(source+'.'+format,format==='csv'?await csv(path):await api(path))
    }catch{ fail('Could not export data. Check the connection and try again.') }
    finally {pending(false)}
  }
  return <>
    {battery&&<div className="twocol"><BatteryPanel s={s}/><section className="panel"><h2>Physical configuration</h2>
      <Detail items={{'Bank':'2 × ASWAR in series','Per unit':'12 V · 18 Ah','Reported groups':s.readings.QBV?.fields.groups,
        'QBCO · unverified units':s.readings.QBCO?.raw,'Last report':time(s.readings.QBV?.ts)}}/>
      <p>Charge and runtime can fluctuate. Avoid using them to plan a shutdown. Charging current and battery health are unavailable.</p></section></div>}
    <section className="panel space-y-5">
      <div className="row wrap"><h2>{battery?'Bank voltage':label}</h2><Range value={range} onChange={choose}/></div>
      {!battery&&<div className="flex flex-wrap gap-3">
        <select aria-label="History source" value={source} onChange={e=>select(e.target.value)}>{['USB','Simulation','Replay','Termux'].map(x=><option key={x}>{x}</option>)}</select>
        <select aria-label="Measurement" value={metric} onChange={e=>setMetric(e.target.value as Metric)}>{Object.entries(metrics).map(([k,[v]])=><option value={k} key={k}>{v}</option>)}</select>
      </div>}
      {missing||stats.error?<p className="caution">{missing||stats.error}</p>:rows.length&&stats.data?.count?
      <><Chart rows={rows} fields={[metric]} light={light}/>
        <div className="stats"><span>Min <b>{fmt(stats.data?.minimum)} {unit}</b></span><span>Average <b>{fmt(stats.data?.average)} {unit}</b></span>
        <span>Max <b>{fmt(stats.data?.maximum)} {unit}</b></span><span>Samples <b>{stats.data?.count}</b></span></div></>:<p className="empty">{!stats.data?'Loading measurements…':source==='Termux'?'No readings here. Import a Termux copy on the phone, then choose All.':'No measurements here. Try another range or measurement.'}</p>}
      <div className="flex gap-3 flex-wrap items-center"><button className="secondary" disabled={saving||!rows.length} onClick={()=>save('csv')}><Download size={15}/>CSV</button><button className="secondary" disabled={saving||!rows.length} onClick={()=>save('json')}>JSON</button><p>{saving?'Preparing download…':'Latest 2,000 samples · all measurements'}</p></div>
      {error&&<p role="alert" className="caution">{error}</p>}
    </section>
    <section className="panel"><div className="row"><h2>Outages & restorations</h2><Clock3 size={18}/></div>
      {events.data.length===0?<p className="empty">{events.error||'No outages recorded in this range.'}</p>:
        <><p className="mt-4">Outages started · {events.data.filter(e=>e.type==='outage').length} &nbsp; / &nbsp; Time on battery · {Math.round(events.data.reduce((a,e)=>a+(e.durationMs??0),0)/1000)} s in completed sessions</p>
        {events.data.map((e,i)=><div className="event" key={i}>{e.type==='outage'?<RadioTower className="caution"/>:<PlugZap className="mint"/>}
          <b>{e.message}</b><span>{e.durationMs!=null?Math.round(e.durationMs/1000)+' s · ':''}{date(e.ts)}</span></div>)}</>}
    </section>
  </>
}

export function Device({s}:{s:Snapshot}){
  return <>
    <Warnings s={s}/>
    <div className="twocol">
      <section className="panel"><h2>FARBER · reference profile</h2>
        <Detail items={{Model:'WPHVT1K0L',Firmware:'00678.14 · 28 Nov 2019',Protocol:'PI01',Rating:'1000 VA · 800 W derived',
          'Rated power factor':'0.8','Legacy F':'230 V × 4 A ≈ 920 VA',Nominal:'230 V · 50 Hz'}}/>
        <p>Live watts and power factor are unavailable.</p></section>
      <section className="panel"><h2>Communication</h2><Detail items={{Source:s.source,Connection:s.health.message,
          'Valid replies':s.health.successes,Failures:s.health.failures,'Mean latency':s.health.latencyMs+' ms',
          'Last error':s.health.lastError,Descriptor:s.health.descriptor}}/></section>
    </div>
    <section className="panel"><h2>Electrical & temperature readings</h2>
      <p className="mt-2">Expand a query to see its raw reply and how each value was interpreted.</p>
      {Object.entries(s.readings).map(([k,r])=><details key={k}><summary>{k} · {s.capabilities[k].description} {s.stale||s.staleCommands.includes(k)?' · Stale':''}</summary><p>{time(r.ts)}</p><pre>{r.raw}</pre><Detail items={Object.fromEntries(Object.entries(r.fields).map(([key,v])=>[key,String(v??'—')+' · '+(r.quality[key]??'reported')]))}/></details>)}
    </section>
    <section className="panel"><h2>Discovery profile</h2>
      <p className="mt-2">Only validated queries can reach the UPS. The rest are listed for reference.</p>
      {Object.entries(s.capabilities).map(([k,c])=><div className="event" key={k}>{c.validated?<CheckCircle2 className="mint" size={16}/>:<Info size={16}/>}<b>{k}</b> {c.description}<span>{c.validated?'Validated':c.discovery}</span></div>)}
    </section>
  </>
}
