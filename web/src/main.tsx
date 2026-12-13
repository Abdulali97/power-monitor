import {useState,useEffect,useRef, type FormEvent} from 'react'
import {createRoot} from 'react-dom/client'
import {Activity,BatteryMedium,Bell,Check,ChevronRight,Code2,Copy,Cpu,Download,History,LayoutDashboard,LockKeyhole,LogOut,Menu,Moon,Settings,ShieldCheck,SquareTerminal,Sun,Wifi,WifiOff,X} from 'lucide-react'
import {api,date,download,explainError,live,normalizeCode,setToken,signOut,time,validCode,type Session,type Snapshot} from './api'
import {Detail,Device,Overview,Timeline} from './Dashboard'
import './styles.css'

function Brand(){return <div className="brand"><img src="/icon.svg" width="33" height="33" alt=""/>Voltstead</div>}
function Pair({ready,cancel,expired}:{ready:(s:Session)=>void;cancel?:()=>void;expired?:boolean}){
  const [code,set]=useState('')
  const [busy,pending]=useState(false)
  const [error,fail]=useState('')
  const dialog=useRef<HTMLDialogElement>(null)
  useEffect(()=>{ dialog.current?.showModal() },[])
  async function submit(e:FormEvent){
    e.preventDefault()
    if(busy || !validCode(code)) return
    pending(true);fail('')
    try {
      const session=await api<Session>('pair',{code})
      if(cancel && !session.developer){
        signOut(session.token)
        fail('That was a viewer code. Use the code from Developer console.')
        set('')
      }else ready(session)
    }
    catch(e){fail(explainError(e))}
    finally{pending(false)}
  }
  const form=<form onSubmit={submit} className="panel pair space-y-5">
    <div className="row"><Brand/>{cancel&&<button type="button" disabled={busy} onClick={cancel} aria-label="Cancel"><X/></button>}</div>
    <div className="lock"><LockKeyhole/></div>
    <h1 id="pair-title">{cancel?'Developer access':'Pair this browser'}</h1>
    {expired&&<p role="status" className="caution">Your session ended. Pair again to see current readings.</p>}
    {cancel?<p>On the phone, open <b>Device → Developer console</b>. Confirm your screen lock to enable read-only diagnostics for 15 minutes.</p>:
      <ol className="steps">
        <li><span>On the phone, open <b>Settings → Local dashboard</b> in Voltstead.</span></li>
        <li>Check that the SHA-256 fingerprint in your browser’s certificate viewer matches the one on the phone.</li>
      </ol>}
    <label className="block">
      <span className="row mb-2"><b>One-use {cancel?'developer':'viewer'} code</b><span className="muted text-xs">{code.length} / 12</span></span>
      <input aria-label="Pairing code" value={code} placeholder="12 characters" autoComplete="off" autoCapitalize="characters" spellCheck={false}
        disabled={busy} aria-describedby="code-help" onChange={e=>{set(normalizeCode(e.target.value).slice(0,12));fail('')}}/>
    </label>
    <p id="code-help" className="text-sm">{code.length===12&&!validCode(code)?'Check the code. It never contains 0, 1, I, L or O.':cancel?'Use the separate code shown in Developer console.':'The phone shows a new code every five minutes or after each use.'}</p>
    {error&&<p role="alert" className="caution">{error}</p>}
    <button className="primary w-full" disabled={busy||!validCode(code)}>{busy?'Pairing…':'Pair securely'}<ChevronRight size={17}/></button>
    <p className="text-xs">This session stays in this tab. Reloading requires a new code.</p>
  </form>
  return cancel?<dialog ref={dialog} aria-labelledby="pair-title" onCancel={e=>busy?e.preventDefault():cancel()}>{form}</dialog>:form
}

const endpoints:Record<string,string>={
  all:'Latest snapshot, including timestamps, warnings and data quality.',
  status:'Operating mode, USB connection and freshness of the last reading.',
  power:'Most recent electrical sample. Apparent power is measured in VA.',
  battery:'Bank voltage and firmware estimates for charge and runtime.',
  temperatures:'Last temperature probe report from the UPS.',
  alarms:'Warnings in the last snapshot. Check status for stale data.',
  health:'Communication latency, successes, failures and storage errors.',
  device:'Reference model, ratings and battery configuration.',
  capabilities:'Which queries the driver has validated against a recorded reply.',
  configuration:'Cached configuration replies from the UPS.',
  history:'Up to 300 samples from the active source, newest first.',
  statistics:'Minimum, average and maximum input voltage for the active source.',
  outages:'Up to 300 transitions to battery and back to mains.',
  logs:'Recent events and diagnostic actions.',
  diagnostics:'A redacted snapshot for troubleshooting.'
}
function Explorer({developer}:{developer:boolean}){
  const [path,pick]=useState('status')
  const [output,show]=useState('')
  const [error,fail]=useState('')
  const [busy,pending]=useState(false)
  const locked=!developer && ['logs','diagnostics'].includes(path)
  async function send(){
    pending(true);fail('');show('')
    try {show(JSON.stringify(await api(path),null,2))}
    catch(e){fail(explainError(e))}
    finally{pending(false)}
  }
  return <section className="panel space-y-5"><div className="row"><h2>API explorer</h2><a className="link" href="/openapi.json" target="_blank" rel="noreferrer">OpenAPI</a></div>
    <div className="flex gap-3 flex-wrap items-center"><code>GET /api/v1/</code><select aria-label="Endpoint" value={path} disabled={busy} onChange={e=>{pick(e.target.value);show('');fail('')}}>
    {Object.keys(endpoints).map(x=><option key={x}>{x}</option>)}</select>
    <button className="primary" disabled={busy||locked} onClick={send}>{busy?'Sending…':'Send'}</button></div>
    <p>{endpoints[path]}</p>
    {locked&&<p className="caution">Pair with a developer code under Developer to view this endpoint.</p>}
    {error&&<p role="alert" className="caution">{error}</p>}
    {output&&<><h2>Response data</h2><pre tabIndex={0}>{output}</pre></>}</section>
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
  const commands=line.split(',').map(x=>x.trim())
  const repeatLimit=commands.every(c=>c.startsWith('ups.query '))?Math.min(3,Math.floor(4/commands.length)):1
  useEffect(()=>{
    if(session.developer) api<{parsed:string[]}[]>('developer/execute',{command:'help'}).then(r=>suggest(r[0].parsed)).catch(e=>fail(e.message))
  },[session.developer])
  async function submit(e:FormEvent){
    e.preventDefault();fail('');pending(true)
    try {
      const response=await api<Result[]>('developer/execute',{commands,repeat:count})
      output(prev=>[...response,...prev].slice(0,40))
    }catch(e){fail(explainError(e))}
    finally{pending(false)}
  }
  if(!session.developer) return <section className="panel space-y-5"><LockKeyhole className="mint"/><h2>Developer access is locked</h2>
    <p>Open <b>Device → Developer console</b> on the phone. Enter the separate code to inspect live replies and run read-only diagnostics.</p>
    <p>This replaces your viewer session. Access lasts up to 15 minutes and the phone logs each action.</p>
    <button className="primary" onClick={upgrade}>Enter developer code</button></section>
  return <><section className="panel space-y-4"><div className="row wrap"><h2>Read-only console</h2><span className="badge">Until {time(session.expires)}</span></div>
    <p>Try <code>help</code> for a full list or <code>fixture QGS</code> for a recorded reply. Separate up to four commands with commas. Only UPS queries can repeat.</p>
    <form className="cmd flex gap-3 items-center flex-wrap" onSubmit={submit}>
      <input ref={input} aria-label="Command" value={line} list="suggest" spellCheck={false} autoCapitalize="off" autoComplete="off" maxLength={140} onChange={e=>{set(e.target.value);repeat(1);fail('')}}/>
      <datalist id="suggest">{options.map(x=><option key={x} value={x}/>)}</datalist>
      <select value={count} disabled={repeatLimit<2} onChange={e=>repeat(+e.target.value)} aria-label="Repeat query">{[1,2,3].map(i=><option key={i} value={i} disabled={i>repeatLimit}>{i}×</option>)}</select>
      <button className="primary" disabled={busy||commands.length>4||commands.some(c=>!c)}>{busy?'Running…':'Run'}</button>
    </form>
    {commands.length>4&&<p role="alert" className="caution">Send up to four commands at a time.</p>}
    <div className="flex gap-2 flex-wrap">{[...new Set([...results.map(r=>r.command),'help','usb.stats','ups.snapshot','logs.tail','diagnostics.export'])].slice(0,9).map(c=>
      <button className="secondary" key={c} onClick={()=>{set(c);repeat(1);input.current?.focus()}}>{c}</button>)}</div>
    {error&&<p className="caution" role="alert">{error}</p>}
    </section>
    {results.length>0&&<section className="panel space-y-4"><div className="row wrap"><input type="search" placeholder="Search results" aria-label="Search results" onChange={e=>search(e.target.value)}/>
      <button className="secondary" onClick={()=>download('diagnostics.json',results)}><Download size={15}/>Export JSON</button></div>
      {results.filter(r=>JSON.stringify(r).toLowerCase().includes(filter.toLowerCase())).map(r=>
        <div key={r.requestId}><div className="row wrap"><b>{r.command} · {r.durationMs} ms</b><button className="link" onClick={async()=>{
          try{await navigator.clipboard.writeText(JSON.stringify(r,null,2));mark(r.requestId)}catch{fail('Clipboard unavailable. Select the result to copy.')}
        }}>{copied===r.requestId?<Check size={16}/>:<Copy size={16}/>} {copied===r.requestId?'Copied':'Copy'}</button></div>
        {r.error&&<p className="caution" role="alert">{r.error}</p>}
        <pre tabIndex={0}>{JSON.stringify(r,null,2)}</pre></div>)}</section>}</>
}

function prefersLight(){
  try {return localStorage.getItem('theme')==='light'} catch {return false}
}
const nav=[['Overview',LayoutDashboard],['Battery',BatteryMedium],['History',History],['Device',Cpu],['Developer',SquareTerminal],['API explorer',Code2],['Settings',Settings]] as const
function App(){
  const [session,setSession]=useState<Session|null>(null)
  const [expired,expire]=useState(false)
  const [upgrade,elevate]=useState(false)
  const [page,pick]=useState('Overview')
  const [mobile,menu]=useState(false)
  const [status,connection]=useState('Connecting')
  const [s,state]=useState<Snapshot|null>(null)
  const [light,toggle]=useState(prefersLight)
  const [warnings,panel]=useState(false)
  const menuButton=useRef<HTMLButtonElement>(null)
  const drawer=useRef<HTMLElement>(null)
  const popup=useRef<HTMLElement>(null)
  const bell=useRef<HTMLButtonElement>(null)
  useEffect(()=>{
    const theme=light?'light':'dark'
    document.documentElement.dataset.theme=theme
    try {localStorage.setItem('theme',theme)} catch { /* Theme lasts for this tab if storage is disabled. */ }
  },[light])
  useEffect(()=>{
    if(!mobile&&!warnings) return
    if(mobile) drawer.current?.querySelector<HTMLButtonElement>('.selected')?.focus()
    function key(e:KeyboardEvent){
      if(e.key!=='Escape') return
      if(mobile) {menu(false);menuButton.current?.focus()}
      if(warnings) {panel(false);bell.current?.focus()}
    }
    function outside(e:PointerEvent){
      if(!popup.current?.contains(e.target as Node)&&!bell.current?.contains(e.target as Node)) panel(false)
    }
    const wide=matchMedia('(min-width:981px)')
    const resize=()=>{if(wide.matches) menu(false)}
    wide.addEventListener('change',resize)
    document.addEventListener('keydown',key)
    document.addEventListener('pointerdown',outside)
    return ()=>{
      wide.removeEventListener('change',resize)
      document.removeEventListener('keydown',key)
      document.removeEventListener('pointerdown',outside)
    }
  },[mobile,warnings])
  function go(value:string){pick(value);menu(false);panel(false);window.scrollTo(0,0)}
  function exit(ended:boolean){ expire(ended);setToken('');setSession(null);elevate(false);state(null);go('Overview');connection('Connecting') }
  function logout(){signOut();exit(false)}
  function ready(newSession:Session){
    if(session) signOut()
    setToken(newSession.token);setSession(newSession);elevate(false)
  }
  useEffect(()=>{
    if(!session) return
    const controller=new AbortController()
    const revoked=()=>exit(true)
    window.addEventListener('revoked',revoked)
    live(controller.signal,(data,mode)=>{state(data);connection(mode)},()=>connection('Offline'))
    return ()=>{controller.abort();window.removeEventListener('revoked',revoked)}
  },[session])
  if(!session) return <main className="pairing"><Pair ready={ready} expired={expired}/></main>
  const snapshot=s&&status==='Offline'?{...s,stale:true}:s
  return <div className="layout">
    {upgrade&&<Pair ready={ready} cancel={()=>elevate(false)}/>}
    {mobile&&<button className="backdrop" aria-label="Close menu" onClick={()=>menu(false)}/>}
    <aside ref={drawer} id="sidebar" className={mobile?'show':''}>
      <Brand/>
      <nav>{nav.map(([name,Icon],i)=><div key={name}>
        {i===0&&<h3>Monitoring</h3>}{i===4&&<h3>Tools</h3>}
        <button className={page===name?'selected':''} aria-current={page===name?'page':undefined} onClick={()=>go(name)}><Icon size={19}/>{name}</button>
      </div>)}</nav>
      <div className="foot"><Cpu size={20}/><div><b>FARBER UPS</b><p>WPHVT1K0L · PI01</p></div></div>
      <button className="signout" onClick={logout}><LogOut size={17}/>Sign out</button>
    </aside>
    <main className="content" inert={mobile}>
      <header>
        <button ref={menuButton} aria-label="Menu" aria-expanded={mobile} aria-controls="sidebar" className="hamburger icon" onClick={()=>{menu(true);panel(false)}}><Menu/></button>
        <h1>{page}</h1>
        {s&&<span className={'source '+(s.source==='USB'?'usb':'')}><Activity size={14}/>{s.source}</span>}
        <div className="grow"/>
        <span role="status" className={'signal '+(status==='Offline'?'caution':'')}>{status==='Offline'?<WifiOff size={16}/>:<Wifi size={16}/>}{status}</span>
        <button className="icon" aria-label="Switch theme" onClick={()=>toggle(!light)}>{light?<Moon/>:<Sun/>}</button>
        <button ref={bell} className="icon relative" aria-label="Notifications" aria-expanded={warnings} onClick={()=>panel(!warnings)}><Bell/>{!!s?.alarms.length&&<i/>}</button>
        {warnings&&s&&<section ref={popup} className="panel popup space-y-3"><h2>Notifications</h2>
          {s.alarms.map(x=><p key={x}>{x}</p>)}
          {snapshot?.stale||s.staleCommands.includes('QWS')||!s.readings.QWS?<p>Warning status unavailable</p>:!s.alarms.length&&<p>No active warnings</p>}
          {s.health.lastError&&<p>{s.health.lastError}</p>}
          <button className="link" onClick={()=>go('History')}>Outage history</button></section>}
      </header>
      <div className="workspace">
        {status==='Offline'?<div role="alert" className="alert">Gateway offline. Readings are stale. Check the HTTPS address in Settings while we reconnect.</div>:
          s?.stale&&<div role="alert" className="alert">Waiting for fresh data · {s.health.message}</div>}
        {!snapshot?<p className="empty">Connecting to the phone…</p>:<>
          <div className="row sub"><span><span className={'unitdot '+(snapshot.stale?'caution':'')}/>FARBER <b>WPHVT1K0L</b></span><span>{snapshot.stale?'Last sample':'Updated'} {time(snapshot.power?.ts)}</span></div>
          {page==='Overview'&&<Overview s={snapshot} light={light} go={go}/>}
          {page==='Battery'&&<Timeline key="battery" s={snapshot} light={light} battery/>}
          {page==='History'&&<Timeline key="history" s={snapshot} light={light}/>}
          {page==='Device'&&<Device s={snapshot}/>}
          {page==='API explorer'&&<Explorer developer={session.developer}/>}
          {page==='Developer'&&<Console session={session} upgrade={()=>elevate(true)}/>}
          {page==='Settings'&&<section className="panel space-y-5">
            <div className="row"><h2>Browser session</h2><ShieldCheck className="mint"/></div>
            <Detail items={{Connection:location.origin,Source:snapshot.source,Access:session.developer?'Developer':'Viewer',Expires:date(session.expires)}}/>
            <p>Bookmark the full HTTPS address, including the port. You’ll need a fresh code each time you open the dashboard.</p>
            <p>Change the monitoring source, Wi-Fi sharing and history retention on the phone. Use <b>Settings → Local dashboard → Revoke all sessions</b> to disconnect all browsers.</p>
            <a href="/notices.txt" className="link" target="_blank" rel="noreferrer">Open-source licenses</a>
            <div className="flex gap-3 flex-wrap"><button className="secondary" onClick={()=>toggle(!light)}>Use {light?'dark':'light'} theme</button>
            <button className="secondary" onClick={logout}>Sign out</button></div>
          </section>}
        </>}
      </div>
    </main>
  </div>
}
createRoot(document.getElementById('root')!).render(<App/>)
