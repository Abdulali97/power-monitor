import {defineConfig} from '@playwright/test'
export default defineConfig({
  testDir:'e2e',workers:1,timeout:60000,retries:0,
  use:{baseURL:'https://127.0.0.1:9443',ignoreHTTPSErrors:true,viewport:{width:1440,height:990}},
  projects:[
    {name:'chromium',use:{browserName:'chromium',launchOptions:{executablePath:process.env.CHROMIUM_PATH}}},
    {name:'firefox',use:{browserName:'firefox'}}
  ]
})
