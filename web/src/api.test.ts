import {afterEach,expect,it,vi} from 'vitest'
import {api,csv,explainError,frames,fmt,normalizeCode,setToken,signOut,validCode} from './api'

afterEach(()=>{
  setToken('')
  vi.unstubAllGlobals()
})

it('accepts grouped and lowercase pairing codes and catches ambiguous characters',()=>{
  const code=normalizeCode(' abcd-2345 \n efgh ')
  expect(code).toBe('ABCD2345EFGH')
  expect(validCode(code)).toBe(true)
  expect(validCode('ABCD2345EFG')).toBe(false)
  for(const character of '0O1LI') expect(validCode(code.slice(1)+character)).toBe(false)
})

it('explains how to recover after a network or pairing failure',()=>{
  expect(explainError(new TypeError('Failed to fetch'))).toContain('HTTPS')
  expect(explainError(new Error('Invalid or expired code'))).toContain('current code')
  expect(explainError(new Error('Try again in one minute'))).toBe('Try again in one minute')
})

it('keeps an old session out of pairing requests and leaves the active session intact',async()=>{
  const network=vi.fn(async(_path:string,_init:RequestInit)=>Response.json({data:true}))
  vi.stubGlobal('fetch',network)
  setToken('viewer')
  await api('pair',{code:'ABCD2345EFGH'})
  signOut('unused')
  await api('status')
  const tokens=network.mock.calls.map(([,init])=>new Headers(init.headers).get('Authorization'))
  expect(tokens).toEqual([null,'Bearer unused','Bearer viewer'])
})

it('ignores a late 401 from a previous session, but handles current CSV revocation',async()=>{
  const dispatchEvent=vi.fn()
  vi.stubGlobal('window',{dispatchEvent})
  vi.stubGlobal('fetch',async()=>Response.json({error:'Expired'},{status:401}))
  setToken('viewer')
  const oldRequest=api('status')
  setToken('developer')
  await expect(oldRequest).rejects.toThrow('Expired')
  expect(dispatchEvent).not.toHaveBeenCalled()
  await expect(csv('history?limit=10')).rejects.toThrow('Export failed')
  expect(dispatchEvent).toHaveBeenCalledOnce()
  expect(dispatchEvent.mock.calls[0][0].type).toBe('revoked')
})

it('renders zero separately from unavailable values',()=>{
  expect(fmt(0)).toBe('0.0')
  expect(fmt(null)).toBe('—')
  expect(fmt(undefined)).toBe('—')
})
it('preserves fragmented server events',()=>{
  const one=frames('data: {"mode":"On mains"}\n\ndata: {"mo')
  expect(one.snapshots[0].mode).toBe('On mains')
  const next=frames(one.rest+'de":"On battery"}\n\n')
  expect(next.snapshots[0].mode).toBe('On battery')
  expect(next.rest).toBe('')
})
