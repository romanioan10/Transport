import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { runtimeExternals, runtimePaths } from '../runtime.config';
export default defineConfig({plugins:[react(),runtimeExternals()],build:{target:'es2022',rollupOptions:{external:Object.keys(runtimePaths),output:{paths:runtimePaths}}}});
