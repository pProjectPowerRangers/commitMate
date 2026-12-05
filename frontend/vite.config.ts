import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

// https://vite.dev/config/
export default defineConfig({
  plugins: [react()],
  server: {
    // 로컬 개발 전용: /api 요청을 백엔드(localhost:8080)로 넘겨서 CORS 없이 호출한다.
    // 빌드 결과물에는 포함되지 않음 → 배포 환경은 Nginx(D-8)에서 같은 도메인으로 묶는다.
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
