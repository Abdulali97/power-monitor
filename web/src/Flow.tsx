import { fmt, type Point } from './api'

export function Flow({p,valid}:{p:Point|null;valid:boolean}){
  const battery=p?.battery
  return <div className={'flow '+(!valid?'paused':battery?'backup':'')}>
    <svg viewBox="0 0 570 123" role="img" aria-label={valid?(battery?'Battery to UPS to load':'Grid to UPS to load'):'Power flow unavailable'}>
      <defs>
        <linearGradient id="case" x1="0" y1="0" x2=".95" y2=".9"><stop stopColor="#414e57"/><stop offset=".45" stopColor="#303c44"/><stop offset="1" stopColor="#202a33"/></linearGradient>
        <linearGradient id="side"><stop stopColor="#1b242a"/><stop offset="1" stopColor="#34424c"/></linearGradient>
        <linearGradient id="glass" x1="0" y1="0" x2="0" y2="1"><stop stopColor="#1b3c3a"/><stop offset="1" stopColor="#112125"/></linearGradient>
        <radialGradient id="light"><stop stopColor="currentColor" stopOpacity=".18"/><stop offset="1" stopColor="currentColor" stopOpacity="0"/></radialGradient>
      </defs>
      <ellipse cx="285" cy="63" rx="155" ry="75" fill="url(#light)"/>
      <g fill="none" stroke="currentColor" strokeLinecap="round" strokeWidth="2">
        <path d="M118 65H241M330 65H452" opacity=".35"/>
        <path className="pulses" d="M118 65H241M330 65H452" strokeWidth="3" strokeDasharray="4 23"/>
        <path d="m182 60 5 5-5 5m207-10 5 5-5 5" strokeWidth="2.5"/>
      </g>
      <g stroke="var(--steel)" strokeWidth="2.2" fill="none" strokeLinejoin="round" strokeLinecap="round">
        {battery?<g><rect x="51" y="47" width="58" height="44" rx="5"/><path d="M61 47v-7h10v7m19 0v-7h10v7M62 68h10m-5-5v10m21-5h10"/></g>:
        <g><path d="M58 104 80 15l22 89M58 104l33-29-23-22M102 104 69 75l23-22M74 37H53l24-12m10 12h20L83 25M70 55H43l29-11m17 11h28L88 44M65 74H37l31-11m27 11h28L92 63M54 104h52"/>
        <path d="M53 37v6m54-6v6M43 55v6m74-6v6M37 74v6m86-6v6" stroke="currentColor" strokeWidth="3"/></g>}
        <g><rect x="448" y="31" width="86" height="58" rx="6" fill="var(--screen)"/><path d="M449 79h84M484 90l-2 10h18l-2-10m-23 11h32"/>
          <path d="M461 59h13l6-11 9 22 9-28 6 17h16" stroke="currentColor" strokeWidth="2.8"/></g>
      </g>
      <ellipse cx="284" cy="110" rx="63" ry="8" fill="#000" opacity=".22"/>
      <g strokeLinejoin="round">
        <path d="M246 20 265 8h58l-17 12Z" fill="#53616a" stroke="#66757e"/>
        <path d="M306 20 323 8v89l-17 13Z" fill="url(#side)" stroke="#495762"/>
        <rect x="246" y="20" width="60" height="90" rx="3" fill="url(#case)" stroke="#536470"/>
        <rect x="254" y="28" width="44" height="30" rx="3" fill="#111820" stroke="#53606a"/>
        <rect x="258" y="32" width="36" height="15" rx="1" fill="url(#glass)"/>
        <path d="M261 40h6l3-4 4 8 4-9 3 5h9" stroke="currentColor" fill="none" strokeWidth="1.4"/>
        <circle cx="276" cy="52" r="2.4" fill="currentColor"/>
        <path d="M263 52h5m16 0h5" stroke="#53616b" strokeWidth="2" strokeLinecap="round"/>
        {Array.from({length:9},(_,i)=><path key={i} d={'M255 '+(69+i*3.9)+'h42'} stroke="#111a21" strokeWidth="2" strokeLinecap="round"/>)}
        {Array.from({length:6},(_,i)=><path key={i} d={'M311 '+(76+i*4)+'l8-6'} stroke="#141c23" strokeWidth="1.6"/>)}
      </g>
    </svg>
    <div className="flex justify-between flowlabels">
      <div><span>{battery?'Battery':'Grid input'}</span><b>{fmt(battery?p?.bankV:p?.inputV)} <small>V</small></b></div>
      <div><span>UPS output</span><b>{fmt(p?.outputV)} <small>V</small></b></div>
      <div><span>Load</span><b>{fmt(p?.loadPct,0)} <small>%</small></b></div>
    </div>
  </div>
}
