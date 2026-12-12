import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import {readFileSync} from 'node:fs'
export default defineConfig(({command})=>({
  plugins:[react()],
  server:{host:'127.0.0.1',https:command==='serve' && !process.env.VITEST?{pfx:readFileSync('../build/simulation.p12'),passphrase:'local-simulation'}:undefined,proxy:{'/api':{target:'https://127.0.0.1:9443',secure:false,changeOrigin:true,
    configure(proxy) { proxy.on('proxyReq', req=>req.setHeader('origin','https://127.0.0.1:9443')) }}}},
  build:{chunkSizeWarningLimit:700,rollupOptions:{output:{manualChunks:{chart:['echarts/core','echarts/charts','echarts/components','echarts/renderers']}}}}
}))
