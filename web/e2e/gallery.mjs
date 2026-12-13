import { chromium } from 'playwright'
import { readFileSync, mkdirSync } from 'node:fs'
import assert from 'node:assert/strict'

const out='../build/screens'
mkdirSync(out,{recursive:true})
const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH})

async function capture(mobile) {
  const prefix=mobile?'mobile':'desktop'
  const page=await browser.newPage({
    ignoreHTTPSErrors:true,
    viewport:mobile?{width:390,height:844}:{width:1440,height:990}
  })
  page.setDefaultTimeout(12000)
  const errors=[]
  page.on('pageerror',err=>errors.push(err.message))
  const button=(name)=>page.getByRole('button',{name,exact:true})
  const shot=async (name,fullPage=true)=>{
    await page.mouse.move(0,0)
    await page.evaluate(()=>document.fonts.ready)
    await page.waitForTimeout(350)
    assert(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),prefix+' '+name+' overflow')
    await page.screenshot({path:out+'/'+prefix+'-'+name+'.png',fullPage,animations:'disabled'})
    console.log(prefix,name)
  }
  const open=async name=>{
    if(mobile) await page.getByLabel('Menu',{exact:true}).click()
    await button(name).click()
    await page.getByRole('heading',{name,level:1,exact:true}).waitFor()
  }
  const pair=async role=>{
    const log=readFileSync('../build/simulation.log','utf8')
    const code=[...log.matchAll(new RegExp(role+' ([A-Z0-9]{12})','g'))].at(-1)?.[1]
    assert(code,'Missing simulator code')
    await page.getByLabel('Pairing code').fill(code)
    await button('Pair securely').click()
  }
  await page.goto('https://127.0.0.1:9443/')
  await button('Pair securely').waitFor()
  if(process.env.SCENARIO!=='LOW_BATTERY') await shot('pair')
  await pair('Viewer')
  await page.locator('.chart canvas').waitFor()
  if (mobile) await page.getByLabel('Switch theme').click()
  if(process.env.SCENARIO==='LOW_BATTERY'){
    await page.getByText('On battery',{exact:true}).waitFor()
    await page.getByLabel('Notifications',{exact:true}).click()
    await shot('alerts',false)
    await page.close()
    return
  }
  await page.getByText('On mains',{exact:true}).waitFor()
  await shot('overview')
  await open('Battery')
  await page.locator('.stats').waitFor()
  await shot('battery')
  await open('History')
  await page.getByLabel('Measurement').selectOption('loadPct')
  await page.locator('.stats').waitFor()
  await shot('history')
  await open('Device')
  await page.locator('summary').filter({hasText:'QGS ·'}).click()
  await page.evaluate(()=>window.scrollTo(0,0))
  await shot('device')
  await open('API explorer')
  await button('Send').click()
  await page.locator('pre').waitFor()
  await shot('api')
  await open('Settings')
  await shot('settings')
  await open('Developer')
  await button('Enter developer code').click()
  await pair('Developer')
  await button('Run').click()
  await page.locator('pre').first().waitFor()
  await shot('developer')
  assert.deepEqual(errors,[])
  await page.close()
}

try {
  await capture(false)
  await capture(true)
} finally {
  await browser.close()
}
