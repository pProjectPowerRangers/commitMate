import '@mantine/core/styles.css'
import '@mantine/notifications/styles.css'

import { MantineProvider } from '@mantine/core'
import { Notifications } from '@mantine/notifications'
import { QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router/dom'
import { restoreSession } from './api/auth'
import { router } from './app/router'
import { queryClient, setLoginRequiredHandler } from './lib/queryClient'

// 새로고침으로 사라진 Access Token을 Refresh 쿠키로 복원 (StrictMode 이중 실행을 피하려고 렌더 밖에서 한 번만)
void restoreSession()

// 비로그인 사용자의 변경 요청(예: 공개 화면의 "지원하기")이 401이면 로그인 화면으로.
// RequireAuth와 같은 state.from을 넘겨서 로그인 후 보던 화면으로 돌아오게 한다
setLoginRequiredHandler(() => {
  const { location } = router.state
  if (location.pathname === '/login') return
  void router.navigate('/login', { state: { from: location } })
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <MantineProvider>
      <Notifications position="top-right" />
      <QueryClientProvider client={queryClient}>
        <RouterProvider router={router} />
      </QueryClientProvider>
    </MantineProvider>
  </StrictMode>,
)
