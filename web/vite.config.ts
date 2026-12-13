import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { readFileSync } from 'node:fs'

const simulator = 'https://127.0.0.1:9443'

export default defineConfig(({ command }) => ({
  plugins: [react()],
  server: {
    host: '127.0.0.1',
    https: command === 'serve' && !process.env.VITEST
      ? { pfx: readFileSync('../build/simulation.p12'), passphrase: 'local-simulation' }
      : undefined,
    proxy: {
      '/api': {
        target: simulator,
        secure: false,
        changeOrigin: true,
        configure(proxy) {
          proxy.on('proxyReq', req => req.setHeader('origin', simulator))
        }
      }
    }
  },
  build: {
    chunkSizeWarningLimit: 700,
    rolldownOptions: {
      output: {
        codeSplitting: {
          groups: [{ name: 'chart', test: /[\\/]node_modules[\\/](echarts|zrender)[\\/]/ }]
        }
      }
    }
  }
}))
