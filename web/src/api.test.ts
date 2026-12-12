import {expect,it} from 'vitest'
import {frames,fmt} from './api'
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
