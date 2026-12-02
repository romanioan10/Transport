import path from 'node:path';
import type { Plugin } from 'vite';
export const runtimePaths: Record<string,string> = {'react':'/shared/react.js','react/jsx-runtime':'/shared/jsx.js','react-dom/client':'/shared/dom.js','react-router-dom':'/shared/router.js'};
export function runtimeExternals(): Plugin { return {name:'transport-runtime-contracts',enforce:'pre',resolveId(id,importer){ if(!importer || !id.startsWith('.'))return;const target=path.resolve(path.dirname(importer),id).replaceAll('\\','/').replace(/\.tsx?$/,'');if(target.endsWith('/context/auth'))return {id:'/shared/auth.js',external:true};if(target.endsWith('/context/toast'))return {id:'/shared/toast.js',external:true}; }}; }
