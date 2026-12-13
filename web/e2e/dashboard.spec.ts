import {expect,test} from '@playwright/test'
import {readFileSync} from 'node:fs'
const code=(role:string)=>{
  const log=readFileSync(process.env.PM_SIM_LOG||'../build/simulation.log','utf-8')
  return [...log.matchAll(new RegExp(role+' ([A-Z0-9]{12})','g'))].at(-1)?.[1]||''
}
test('paired dashboard streams on desktop and mobile, with scoped diagnostics', async ({page},info)=>{
  const errors:string[]=[]
  page.on('pageerror',e=>errors.push(e.message))
  page.on('response',r=>{ if(r.status()>=400) console.log(r.status(),r.url()) })
  await page.goto('/')
  const pair=async(role:string)=>{
    await page.getByLabel('Pairing code').fill(code(role))
    await page.getByText('Pair securely').click()
  }
  await pair('Viewer')
  await expect(page.getByText('On mains',{exact:true})).toBeVisible({timeout:13000})
  await expect(page.getByText('Live',{exact:true})).toBeVisible()
  const updated=page.getByText(/^Updated /)
  const previous=await updated.textContent()
  await expect(updated).not.toHaveText(previous!,{timeout:10000})
  const width=()=>page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)
  expect(await width()).toBeTruthy()
  await page.screenshot({path:'../build/'+info.project.name+'-desktop.png',fullPage:true})
  await page.getByLabel('Switch theme').click()
  await page.setViewportSize({width:390,height:844})
  await expect.poll(width).toBeTruthy()
  await page.screenshot({path:'../build/'+info.project.name+'-mobile.png',fullPage:true})
  const open=async(name:string)=>{
    await page.getByLabel('Menu',{exact:true}).click()
    await page.getByRole('button',{name,exact:true}).click()
    await expect(page.getByRole('heading',{name,exact:true,level:1})).toBeVisible()
    await expect.poll(width).toBeTruthy()
  }
  await open('History')
  const samples=page.locator('.stats')
  // Allow a full 14 s history refresh plus the API's 9 s request deadline.
  await expect(samples).toContainText(/Samples\s*[1-9]\d*/,{timeout:25000})
  // A missed request during a measurement change should recover on its own.
  const bankStats=/\/api\/v1\/statistics\?.*metric=bankV/
  await page.route(bankStats,route=>route.abort(),{times:1})
  const recovered=page.waitForResponse(r=>bankStats.test(r.url()) && r.ok(),{timeout:13000})
  await page.getByLabel('Measurement').selectOption('bankV')
  await recovered
  await expect(samples).toContainText(/Samples\s*[1-9]\d*/,{timeout:10000})
  await expect(page.getByText('History unavailable · retrying')).toHaveCount(0)
  await open('Battery')
  await expect(page.getByText('Physical configuration')).toBeVisible()
  await open('Device')
  await expect(page.getByText('Discovery profile')).toBeVisible()
  await open('API explorer')
  await page.getByRole('button',{name:'Send'}).click()
  await expect(page.locator('pre')).toContainText('connected')
  await open('Developer')
  await expect(page.getByText('Developer access is locked')).toBeVisible()
  await page.getByText('Enter developer code').click()
  await pair('Developer')
  await page.getByRole('button',{name:'Run',exact:true}).click()
  await expect(page.locator('pre').first()).toContainText('apparentVA')
  await page.getByLabel('Command',{exact:true}).fill('ups.query INVALID')
  await page.getByRole('button',{name:'Run',exact:true}).click()
  await expect(page.getByText('Command or batch not allowed')).toBeVisible()
  await open('Settings')
  await page.locator('main').getByText('Sign out').click()
  await expect(page.getByText('Pair this browser')).toBeVisible()
  expect(errors).toEqual([])
})
