import {useState,useEffect,useRef, type FormEvent} from 'react'
import {createRoot} from 'react-dom/client'
import {Activity,BatteryMedium,Bell,Check,ChevronRight,Code2,Copy,Cpu,Download,History,LayoutDashboard,LockKeyhole,LogOut,Menu,Moon,Settings,ShieldCheck,SquareTerminal,Sun,Wifi,WifiOff,X} from 'lucide-react'
import {api,date,download,live,setToken,time,type Session,type Snapshot} from './api'
import {Detail,Device,Overview,Timeline} from './Dashboard'
import './styles.css'

function Brand(){return <div className="brand"><img src="/icon.svg" width="33" height="33" alt=""/>Power Monitor</div>}
function Pair({ready,cancel}:{ready:(s:Session)=>void;cancel?:()=>void}){
  const [code,set]=useState('')
  const [busy,pending]=useState(false)
  const [error,fail]=useState('')
  async function submit(e:FormEvent){
    e.preventDefault();pending(true);fail('')
    try {ready(await api<Session>('pair',{code:code.toUpperCase().trim()}))}
    catch(e){fail((e as Error).message)}
    finally{pending(false)}
  }
  return <form onSubmit={submit} className="panel pair space-y-5">
    <div className="row"><Brand/>{cancel&&<button type="button" onClick={cancel} aria-label="Cancel"><X/></button>}</div>
    <div className="lock"><LockKeyhole/></div>
    <h1>{cancel?'Developer access':'Pair this browser'}</h1>
    <p>{cancel?'On the phone, open Device → Developer console and enable access for 15 minutes.':'On the phone, open Settings → Local dashboard. Verify the certificate fingerprint before entering the viewer code.'}</p>
    <input aria-label="Pairing code" value={code} placeholder="One-use code" maxLength={12} autoComplete="off" spellCheck={false} onChange={e=>set(e.target.value.toUpperCase())}/>
    {error&&<p role="alert" className="caution">{error}</p>}
    <button className="primary w-full" disabled={busy||code.length!==12}>{busy?'Pairing…':'Pair securely'}<ChevronRight size={17}/></button>
    <p className="text-xs">Local session only. Reloading requires a new code.</p>
  </form>
}

const endpoints=['all','status','power','battery','temperatures','alarms','health','device','capabilities','configuration','history','statistics','outages','logs','diagnostics']
function Explorer(){
  const [path,pick]=useState('status')
  const [output,show]=useState('')
  return <section className="panel space-y-5"><div className="row"><h2>API explorer</h2><a className="link" href="/openapi.json" target="_blank" rel="noreferrer">OpenAPI</a></div>
    <div className="flex gap-3 flex-wrap items-center"><code>GET /api/v1/</code><select aria-label="Endpoint" value={path} onChange={e=>pick(e.target.value)}>
    {endpoints.map(x=><option key={x}>{x}</option>)}</select>
    <button className="primary" onClick={()=>api(path).then(d=>show(JSON.stringify(d,null,2))).catch(e=>show(e.message))}>Send</button></div>
    {output&&<pre>{output}</pre>}</section>
}
type Result={requestId:string;command:string;durationMs:number;timestamp:number;error:string|null}
function Console({upgrade,session}:{upgrade:()=>void;session:Session}){
  const [line,set]=useState('ups.query QGS')
  const [options,suggest]=useState<string[]>([])
  const [results,output]=useState<Result[]>([])
  const [filter,search]=useState('')
  const [error,fail]=useState('')
  const [busy,pending]=useState(false)
  const [copied,mark]=useState('')
  const input=useRef<HTMLInputElement>(null)
  const [count,repeat]=useState(1)
  useEffect(()=>{
    if(session.developer) api<{parsed:string[]}[]>('developer/execute',{command:'help'}).then(r=>suggest(r[0].parsed)).catch(e=>fail(e.message))
  },[session.developer])
  async function submit(e:FormEvent){
    e.preventDefault();fail('');pending(true)
    try {
      const response=await api<Result[]>('developer/execute',{commands:line.split(',').map(x=>x.trim()),repeat:count})
      output(prev=>[...response,...prev].slice(0,40))
    }catch(e){fail((e as Error).message)}
    finally{pending(false)}
  }
  if(!session.developer) return <section className="panel space-y-5"><LockKeyhole className="mint"/><h2>Developer access is locked</h2><p>Enable access on the phone and pair with a separate developer code.</p><button className="primary" onClick={upgrade}>Enter developer code</button></section>
  return <><section className="panel space-y-4"><div className="row"><h2>Read-only console</h2><span className="badge">Until {time(session.expires)}</span></div>
    <p>Use help or select a suggestion. Separate up to four commands with commas. Use fixture QGS to inspect a recorded reply.</p>
    <form className="cmd flex gap-3 items-center flex-wrap" onSubmit={submit}>
      <input ref={input} aria-label="Command" value={line} list="suggest" spellCheck={false} maxLength={140} onChange={e=>set(e.target.value)}/>
      <datalist id="suggest">{options.map(x=><option key={x} value={x}/>)}</datalist>
      <select value={count} onChange={e=>repeat(+e.target.value)} aria-label="Repeat query">{[1,2,3].map(i=><option key={i} value={i}>{i}×</option>)}</select>
      <button className="primary" disabled={busy||!line}>{busy?'Running…':'Run'}</button>
    </form>
    <div className="flex gap-2 flex-wrap">{[...new Set([...results.map(r=>r.command),'help','usb.stats','ups.snapshot','logs.tail','diagnostics.export'])].slice(0,9).map(c=>
      <button className="outline" key={c} onClick={()=>{set(c);repeat(1);input.current?.focus()}}>{c}</button>)}</div>
    {error&&<p className="caution">{error}</p>}
    </section>
    <section className="panel space-y-4"><div className="row wrap"><input type="search" placeholder="Search results" aria-label="Search results" onChange={e=>search(e.target.value)}/>
      <button className="outline" onClick={()=>download('diagnostics.json',results)}><Download size={15}/>Export JSON</button></div>
      {results.filter(r=>JSON.stringify(r).toLowerCase().includes(filter.toLowerCase())).map(r=>
        <div key={r.requestId}><div className="row wrap"><b>{r.command} · {r.durationMs} ms</b><button className="link" onClick={async()=>{
          try{await navigator.clipboard.writeText(JSON.stringify(r,null,2));mark(r.requestId)}catch{fail('Clipboard unavailable. Select the result to copy.')}
        }}>{copied===r.requestId?<Check size={16}/>:<Copy size={16}/>} Copy</button></div><pre>{JSON.stringify(r,null,2)}</pre></div>)}</section></>
}

const nav=[['Overview',LayoutDashboard],['Battery',BatteryMedium],['History',History],['Device',Cpu],['Developer',SquareTerminal],['API explorer',Code2],['Settings',Settings]] as const
function App(){
  const [session,setSession]=useState<Session|null>(null)
  const [upgrade,elevate]=useState(false)
  const [page,pick]=useState('Overview')
  const [mobile,menu]=useState(false)
  const [status,connection]=useState('Connecting')
  const [s,state]=useState<Snapshot|null>(null)
  const [light,toggle]=useState(localStorage.getItem('theme')==='light')
  const [warnings,panel]=useState(false)
  useEffect(()=>{document.documentElement.dataset.theme=light?'light':'dark';localStorage.setItem('theme',light?'light':'dark')},[light])
  function go(value:string){pick(value);menu(false);panel(false);window.scrollTo(0,0)}
  function exit(){ setToken('');setSession(null);elevate(false);state(null);go('Overview');connection('Connecting') }
  function logout(){api('logout',{}).catch(()=>{});exit()}
  function ready(newSession:Session){
    if(session) api('logout',{}).catch(()=>{})
    setToken(newSession.token);setSession(newSession);elevate(false)
  }
  useEffect(()=>{
    if(!session) return
    const controller=new AbortController()
    window.addEventListener('revoked',exit)
    live(controller.signal,(data,mode)=>{state(data);connection(mode)},()=>connection('Offline'))
    return ()=>{controller.abort();window.removeEventListener('revoked',exit)}
  },[session])
  if(!session) return <main className="pairing"><Pair ready={ready}/></main>
  return <div className="layout">
    {upgrade&&<div className="shade"><Pair ready={ready} cancel={()=>elevate(false)}/></div>}
    {mobile&&<button className="backdrop" aria-label="Close menu" onClick={()=>menu(false)}/>}
    <aside className={mobile?'show':''}>
      <Brand/>
      <nav>{nav.map(([name,Icon],i)=><div key={name}>
        {i===0&&<h3>Monitoring</h3>}{i===4&&<h3>Tools</h3>}
        <button className={page===name?'selected':''} onClick={()=>go(name)}><Icon size={19}/>{name}</button>
      </div>)}</nav>
      <div className="foot"><Cpu size={20}/><div><b>FARBER UPS</b><p>WPHVT1K0L · PI01</p></div></div>
      <button className="signout" onClick={logout}><LogOut size={17}/>Sign out</button>
    </aside>
    <main className="content">
      <header>
        <button aria-label="Menu" className="hamburger icon" onClick={()=>menu(true)}><Menu/></button>
        <h1>{page}</h1>
        {s&&<span className={'source '+(s.source==='USB'?'usb':'')}><Activity size={14}/>{s.source}</span>}
        <div className="grow"/>
        <span className={'signal '+(status==='Offline'?'caution':'')}>{status==='Offline'?<WifiOff size={16}/>:<Wifi size={16}/>}{status}</span>
        <button className="icon" aria-label="Switch theme" onClick={()=>toggle(!light)}>{light?<Moon/>:<Sun/>}</button>
        <button className="icon relative" aria-label="Notifications" onClick={()=>panel(!warnings)}><Bell/>{!!s?.alarms.length&&<i/>}</button>
        {warnings&&s&&<section className="panel popup space-y-3"><h2>Notifications</h2>
          {s.alarms.map(x=><p key={x}>{x}</p>)}
          {s.stale||s.staleCommands.includes('QWS')||!s.readings.QWS?<p>Warning status unavailable</p>:!s.alarms.length&&<p>No active warnings</p>}
          {s.health.lastError&&<p>{s.health.lastError}</p>}
          <button className="link" onClick={()=>go('History')}>Outage history</button></section>}
      </header>
      <div className="workspace">
        {status==='Offline'&&<div role="alert" className="alert">Gateway offline · readings are stale. Reconnecting…</div>}
        {s?.stale&&<div role="alert" className="alert">Waiting for fresh data · {s.health.message}</div>}
        {!s?<p className="empty">Connecting to the phone…</p>:<>
          <div className="row sub"><span><span className="unitdot"/>FARBER <b>WPHVT1K0L</b></span><span>Updated {time(s.power?.ts)}</span></div>
          {page==='Overview'&&<Overview s={status==='Offline'?{...s,stale:true}:s} light={light} go={go}/>}
          {page==='Battery'&&<Timeline key="battery" s={s} light={light} battery/>}
          {page==='History'&&<Timeline key="history" s={s} light={light}/>}
          {page==='Device'&&<Device s={s}/>}
          {page==='API explorer'&&<Explorer/>}
          {page==='Developer'&&<Console session={session} upgrade={()=>elevate(true)}/>}
          {page==='Settings'&&<section className="panel space-y-5">
            <div className="row"><h2>Browser session</h2><ShieldCheck className="mint"/></div>
            <Detail items={{Connection:location.host,Source:s.source,Access:session.developer?'Developer':'Viewer',Expires:date(session.expires)}}/>
            <p>Change monitoring, Wi-Fi sharing and retention on the Android phone.</p>
            <a href="/notices.txt" className="link" target="_blank" rel="noreferrer">Open-source licenses</a>
            <div className="flex gap-3 flex-wrap"><button className="outline" onClick={()=>toggle(!light)}>Use {light?'dark':'light'} theme</button>
            <button className="outline" onClick={logout}>Sign out</button></div>
          </section>}
        </>}
      </div>
    </main>
  </div>
}
createRoot(document.getElementById('root')!).render(<App/>)
