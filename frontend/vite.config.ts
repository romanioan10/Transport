import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'
import { resolveGateway } from './dev-gateway.mjs'

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'DEV_API_')
  return {
    plugins: [react()],
    server: {
      host: '127.0.0.1',
      port: 5173,
      strictPort: false,
      proxy: {
        '/api': {
          target: resolveGateway({target: env.DEV_API_TARGET}).origin,
          changeOrigin: false,
          configure(proxy) {
            proxy.on('proxyReq', (outgoing, request) => {
              if (!request.headers.origin || !request.headers.host) return
              try {
                const frontend = new URL(`http://${request.headers.host}`)
                if (['localhost', '127.0.0.1'].includes(frontend.hostname)
                  && new URL(request.headers.origin).origin === frontend.origin) {
                  outgoing.removeHeader('origin')
                }
              } catch { /* Leave foreign or malformed origins for backend CORS. */ }
            })
          },
        },
      },
    },
  }
})
