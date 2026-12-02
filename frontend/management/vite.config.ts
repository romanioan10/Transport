import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { runtimeExternals, runtimePaths } from '../runtime.config';
export default defineConfig({define:{"process.env.NODE_ENV":JSON.stringify("production")},plugins:[react(),runtimeExternals()],build:{target:'es2022',lib:{entry:'src/remote.ts',formats:['es'],fileName:()=> 'remote.js'},rollupOptions:{external:Object.keys(runtimePaths),output:{paths:runtimePaths}}}});
