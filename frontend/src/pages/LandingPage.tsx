import { useCallback, useEffect, useRef, useState, type CSSProperties } from 'react'
import { Link } from 'react-router'
import { BrandLogo } from '../components/BrandLogo'
import './landing/landing.css'
import { CollabSection, RecruitSection, TeamSection, WrapUpSection } from './landing/StepSections'

// 소개(랜딩) 화면 /welcome. 공통 상단 바(AppLayout) 없이 전체 화면으로 스크롤하며 넘긴다.
// "회원가입 없이 시작하기"는 비로그인도 볼 수 있는 프로젝트 찾기(/)로 보낸다.

const STEPS = ['모집', '팀 구성', '협업', '마무리']
const SECTION_COUNT = 5 // STEP 1~4 + 마지막 안내

const JOURNEY = [
  { label: '모집', desc: '빈 곳에 맞는 지원자', icon: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8M19 8v6M22 11h-6' },
  { label: '팀 구성', desc: '승인하고 정원 채우기', icon: 'M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8M23 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75' },
  { label: '협업', desc: '링크 · 체크인 · 모임 시간', icon: 'M3 3h7v7H3zM14 3h7v7h-7zM14 14h7v7h-7zM3 14h7v7H3z' },
  { label: '마무리', desc: '서로 평가하고 다음으로', icon: 'M4 22V4M4 4h13l-2 4 2 4H4' },
]

const delay = (s: number): CSSProperties => ({ animationDelay: `${s}s` })

export default function LandingPage() {
  const scrollRef = useRef<HTMLDivElement>(null)
  const [top, setTop] = useState(0)
  const [seen, setSeen] = useState<boolean[]>(() => Array(SECTION_COUNT).fill(false))
  const [active, setActive] = useState(-1)
  const [atEnd, setAtEnd] = useState(false)

  // 섹션 위치로 "본 섹션(애니메이션 시작)", 지금 단계, 마지막 화면 여부를 계산한다
  const update = useCallback(() => {
    const el = scrollRef.current
    if (!el) return
    const vh = el.clientHeight
    const base = el.getBoundingClientRect().top
    const tops = Array.from({ length: SECTION_COUNT }, (_, i) => {
      const sec = el.querySelector(`[data-sec="${i}"]`)
      return sec ? sec.getBoundingClientRect().top - base : Infinity
    })
    setTop(el.scrollTop)
    setSeen((prev) => {
      const next = prev.map((v, i) => v || tops[i] < vh * 0.7)
      return next.some((v, i) => v !== prev[i]) ? next : prev
    })
    let current = -1
    for (let i = 0; i < STEPS.length; i++) if (tops[i] < vh * 0.5) current = i
    setActive(current)
    setAtEnd(tops[SECTION_COUNT - 1] < vh * 0.5)
  }, [])

  useEffect(() => {
    update()
    window.addEventListener('resize', update)
    return () => window.removeEventListener('resize', update)
  }, [update])

  // 첫 화면에는 큰 버튼이, 마지막 화면에는 안내 버튼이 있어서 상단 버튼은 그 사이에서만 보인다
  const navOn = top > 40 && !atEnd

  return (
    <div ref={scrollRef} className="lp" onScroll={update}>
      <header className={`lp-header ${top > 8 ? 'scrolled' : ''} ${navOn ? 'nav-on' : ''}`}>
        <Link to="/welcome" className="lp-logo" onClick={() => scrollRef.current?.scrollTo({ top: 0, behavior: 'smooth' })}>
          <BrandLogo />
        </Link>
        <ol className="lp-steps" aria-label="프로젝트 단계">
          {STEPS.map((label, i) => (
            <li key={label} className={i === active ? 'active' : i < active ? 'done' : ''}>
              {i + 1} {label}
            </li>
          ))}
        </ol>
        <nav className="lp-nav" aria-hidden={!navOn}>
          <Link to="/" className="lp-text-link lp-hide" tabIndex={navOn ? 0 : -1}>
            회원가입 없이 시작
          </Link>
          <Link to="/login" className="lp-btn lp-btn-sm lp-btn-line" tabIndex={navOn ? 0 : -1}>
            로그인
          </Link>
          <Link to="/signup" className="lp-btn lp-btn-sm lp-btn-fill" tabIndex={navOn ? 0 : -1}>
            회원가입
          </Link>
        </nav>
      </header>

      <section className="lp-sec on lp-snap lp-hero">
        <p className="lp-up lp-eyebrow" style={{ marginBottom: 18 }}>
          팀원 모집부터 프로젝트 마무리까지
        </p>
        <h1 className="lp-up" style={delay(0.1)}>
          프로젝트의 시작부터 끝까지,
          <br />
          <span>CommitMate</span>와 함께
        </h1>
        <p className="lp-up lp-lead" style={{ margin: '22px auto 0', maxWidth: 800, ...delay(0.2) }}>
          필요한 팀원을 찾고, 팀을 꾸리고, 함께 일하는 모든 순간이 한곳에서 이어져요
        </p>
        <div className="lp-up" style={{ marginTop: 36, display: 'flex', flexWrap: 'wrap', justifyContent: 'center', gap: 14, ...delay(0.3) }}>
          <Link to="/login" className="lp-btn lp-btn-lg lp-btn-fill">
            로그인 하기
          </Link>
          <Link to="/signup" className="lp-btn lp-btn-lg lp-btn-line">
            회원가입 하기
          </Link>
        </div>
        <Link to="/" className="lp-up lp-text-link" style={{ minHeight: 48, marginTop: 8, fontSize: 16, ...delay(0.4) }}>
          회원가입 없이 시작하기 →
        </Link>

        <div className="lp-journey" aria-hidden="true">
          <div className="lp-journey-line" style={{ background: '#D6E4FA' }} />
          <div
            className="lp-bar lp-journey-line"
            style={{ background: '#1971C2', animationDuration: '.9s', animationDelay: '.4s', animationTimingFunction: 'linear' }}
          />
          <div className="lp-journey-grid">
            {JOURNEY.map((j, i) => (
              <div key={j.label} className="lp-pop lp-journey-node" style={delay(0.4 + i * 0.3)}>
                <div className="lp-journey-icon">
                  <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <path d={j.icon} />
                  </svg>
                </div>
                <p style={{ margin: 0, fontSize: 17, fontWeight: 700 }}>{j.label}</p>
                <p style={{ margin: 0, fontSize: 14, color: '#4A5568' }}>{j.desc}</p>
              </div>
            ))}
          </div>
        </div>
      </section>

      <RecruitSection index={0} on={seen[0]} />
      <TeamSection index={1} on={seen[1]} />
      <CollabSection index={2} on={seen[2]} />
      <WrapUpSection index={3} on={seen[3]} />

      <section data-sec={4} className={`lp-sec lp-snap lp-cta ${seen[4] ? 'on' : ''}`}>
        <h2 className="lp-up lp-h2" style={{ lineHeight: 1.3 }}>
          다음 프로젝트,
          <br />
          CommitMate에서 시작해 보세요
        </h2>
        {/* 버튼 이름·순서는 첫 화면과 같게 둔다 (로그인 → 회원가입 → 회원가입 없이 시작) */}
        <div className="lp-up" style={{ marginTop: 40, display: 'flex', flexWrap: 'wrap', justifyContent: 'center', gap: 14, ...delay(0.15) }}>
          <Link to="/login" className="lp-btn lp-btn-lg lp-btn-white">
            로그인 하기
          </Link>
          <Link to="/signup" className="lp-btn lp-btn-lg lp-btn-ghost">
            회원가입 하기
          </Link>
        </div>
        <Link to="/" className="lp-up lp-text-link" style={{ minHeight: 48, marginTop: 10, fontSize: 16, color: '#FFFFFF', textDecoration: 'underline', ...delay(0.3) }}>
          회원가입 없이 시작하기 →
        </Link>
      </section>
    </div>
  )
}
