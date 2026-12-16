import { createBrowserRouter } from 'react-router'
import { RequireAuth } from '../auth/RequireAuth'
import { AppLayout } from '../layouts/AppLayout'
import LandingPage from '../pages/LandingPage'
import LoginPage from '../pages/LoginPage'
import MyPage from '../pages/MyPage'
import NotFoundPage from '../pages/NotFoundPage'
import PaymentFailPage from '../pages/PaymentFailPage'
import PaymentSuccessPage from '../pages/PaymentSuccessPage'
import ProfileEditPage from '../pages/ProfileEditPage'
import ProjectDetailPage from '../pages/ProjectDetailPage'
import ProjectFormPage from '../pages/ProjectFormPage'
import ProjectListPage from '../pages/ProjectListPage'
import ProjectManagePage from '../pages/ProjectManagePage'
import ProjectReviewPage from '../pages/ProjectReviewPage'
import SignupPage from '../pages/SignupPage'
import UserProfilePage from '../pages/UserProfilePage'
import WorkspaceListPage from '../pages/WorkspaceListPage'
import WorkspacePage from '../pages/WorkspacePage'

// MVP 8화면 = 10경로 (로그인/회원가입, 등록/수정이 각각 경로 2개) + 협업 공간 2경로(목록·상세)
// 공개 화면은 비로그인도 볼 수 있고, RequireAuth 아래는 로그인이 필요하다.
export const router = createBrowserRouter([
  // 소개(랜딩): 공통 상단 바 없이 전체 화면으로 보여 준다
  { path: 'welcome', element: <LandingPage /> },
  {
    element: <AppLayout />,
    children: [
      // 공개
      { index: true, element: <ProjectListPage /> },
      { path: 'login', element: <LoginPage /> },
      { path: 'signup', element: <SignupPage /> },
      { path: 'users/:userId', element: <UserProfilePage /> },
      { path: 'projects/:projectId', element: <ProjectDetailPage /> },

      // 로그인 필요
      {
        element: <RequireAuth />,
        children: [
          { path: 'profile/edit', element: <ProfileEditPage /> },
          { path: 'projects/new', element: <ProjectFormPage /> },
          { path: 'projects/:projectId/edit', element: <ProjectFormPage /> },
          { path: 'projects/:projectId/manage', element: <ProjectManagePage /> },
          // 팀원 평가 (B-8): 완료된 프로젝트의 팀원만
          { path: 'projects/:projectId/reviews', element: <ProjectReviewPage /> },
          { path: 'mypage', element: <MyPage /> },
          // 토스 결제창에서 돌아오는 결과 화면 (A-8). 승인 API에 로그인이 필요해서 RequireAuth 아래에 둔다
          { path: 'payments/success', element: <PaymentSuccessPage /> },
          { path: 'payments/fail', element: <PaymentFailPage /> },
          // 협업 공간: 목록과 팀별 상세 (팀원만)
          { path: 'workspaces', element: <WorkspaceListPage /> },
          { path: 'workspaces/:projectId', element: <WorkspacePage /> },
        ],
      },

      { path: '*', element: <NotFoundPage /> },
    ],
  },
])
