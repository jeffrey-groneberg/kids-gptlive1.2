import react from '@vitejs/plugin-react';
import {defineConfig} from 'vite';

const server = process.env.ASSIST_SERVER ?? 'http://localhost:8080';

export default defineConfig({
  plugins: [react()],
  build: {target: 'es2022'},
  server: {port: 5180, host: '127.0.0.1', proxy: {'/api': {target: server, ws: true}}},
});
