import { useEffect, useState, type CSSProperties } from 'react'
import { DEFAULT_STAGES } from '../../constants/progress'
import { MAX_TEMPERATURE } from '../../lib/temperature'

// 랜딩 STEP 1~4. 화면의 수치·이름은 모두 예시이며 실제 데이터를 부르지 않는다.

const delay = (s: number): CSSProperties => ({ animationDelay: `${s}s` })

type SectionProps = { on: boolean }
const secClass = (on: boolean, extra = '') => `lp-sec lp-snap ${extra} ${on ? 'on' : ''}`

const TERMS = [
  { term: '팀 밸런스', desc: '요구 기술마다 우리 팀이 어디까지 채웠는지 한눈에 봐요' },
  { term: '매칭 점수', desc: '지원자가 프로젝트 조건과 얼마나 맞는지 나타내요' },
  { term: '팀 기여도', desc: '합류했을 때 팀의 빈 곳을 얼마나 채우는지 미리 계산해요' },
]

const BALANCE = [
  { name: 'Spring Boot', w: 75, req: 75, ok: true, label: '충족' },
  { name: 'React', w: 25, req: 75, ok: false, label: '부족 · Lv.1 / 3' },
  { name: 'Figma', w: 0, req: 50, ok: false, label: '팀에 없음' },
]

export function RecruitSection({ on, index }: SectionProps & { index: number }) {
  return (
    <section data-sec={index} className={secClass(on)}>
      <div className="lp-inner lp-row">
        <div className="lp-col">
          <p className="lp-up lp-eyebrow">STEP 1 · 모집</p>
          <h2 className="lp-up lp-h2" style={delay(0.1)}>
            팀의 빈 곳을 보고,
            <br />
            우리 팀에서 꼭 필요한 사람을 찾아요
          </h2>
          <p className="lp-up lp-lead" style={delay(0.2)}>
            요구 기술과 지금 팀의 레벨을 비교해 부족한 곳을 보여 주고,
            <br />그 빈 곳을 채워 줄 지원자를 먼저 추천해요.
          </p>
          {/* 화면에 나오는 세 지표의 뜻 (docs/algorithm.md 정의). 점수는 판단을 돕는 지표라 평가하는 말투를 피한다 */}
          <dl className="lp-terms">
            {TERMS.map((t, i) => (
              <div key={t.term} className="lp-up" style={delay(0.3 + i * 0.1)}>
                <dt>{t.term}</dt>
                <dd>{t.desc}</dd>
              </div>
            ))}
          </dl>
        </div>
        <div className="lp-up lp-col lp-card lp-visual" style={delay(0.2)}>
          <p className="lp-card-title">팀 밸런스</p>
          {BALANCE.map((b) => (
            <div key={b.name}>
              <div className="lp-meter-head">
                <span>{b.name}</span>
                <b className={b.ok ? '' : 'lp-warn'} style={{ color: b.ok ? '#237032' : '#A3410A' }}>
                  {b.label}
                </b>
              </div>
              <div className="lp-track">
                <div
                  className="lp-bar lp-fill"
                  style={{ width: `${b.w}%`, background: b.ok ? '#2F9E44' : '#F08C3A', ...delay(0.4) }}
                />
                <div className="lp-req" style={{ left: `${b.req}%` }} />
              </div>
            </div>
          ))}
          <div
            className="lp-pop"
            style={{
              marginTop: 6,
              padding: '16px 18px',
              borderRadius: 16,
              background: '#F4F8FE',
              border: '1px solid #9CC2EE',
              display: 'flex',
              gap: 16,
              alignItems: 'center',
              ...delay(1),
            }}
          >
            <div style={{ position: 'relative', width: 64, height: 64, flex: 'none' }}>
              <svg aria-hidden="true" width="64" height="64" viewBox="0 0 64 64" style={{ transform: 'rotate(-90deg)' }}>
                <circle cx="32" cy="32" r="28" fill="#FFFFFF" stroke="#E3ECF8" strokeWidth="5" />
                <circle
                  className="lp-ring"
                  cx="32"
                  cy="32"
                  r="28"
                  fill="none"
                  stroke="#1971C2"
                  strokeWidth="5"
                  strokeLinecap="round"
                  strokeDasharray="176"
                  style={{ strokeDashoffset: 23 }}
                />
              </svg>
              <div
                className="lp-num"
                style={{ position: 'absolute', inset: 0, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 20, fontWeight: 700 }}
              >
                87
              </div>
            </div>
            <div>
              <p style={{ margin: 0, fontSize: 16, fontWeight: 700 }}>
                지원자 A <span style={{ fontSize: 13, fontWeight: 500, color: '#4A5568' }}>FRONTEND · 추천</span>
              </p>
              <p className="lp-num" style={{ margin: '4px 0 0', fontSize: 14, color: '#1971C2' }}>
                <b>기여도 87</b> <span style={{ color: '#4A5568' }}>· 매칭 62</span>
              </p>
              <p style={{ margin: '4px 0 0', fontSize: 14, color: '#4A5568' }}>React 빈 곳을 요구 레벨까지 채워 줘요</p>
            </div>
          </div>
        </div>
      </div>
    </section>
  )
}

const FILLS = [
  { name: 'Spring Boot', w: 100, d: 0.5 },
  { name: 'React', w: 33, d: 0.8 },
  { name: 'Figma', w: 0, d: 1.1 },
]

export function TeamSection({ on, index }: SectionProps & { index: number }) {
  return (
    <section data-sec={index} className={secClass(on, 'lp-white')}>
      <div className="lp-inner lp-row reverse">
        <div className="lp-col">
          <p className="lp-up lp-eyebrow">STEP 2 · 팀 구성</p>
          <h2 className="lp-up lp-h2" style={delay(0.1)}>
            <span className="lp-nowrap">부족한 역량을 채우며,</span>
            <br />
            <span className="lp-nowrap">우리 팀을 완성해요</span>
          </h2>
          <p className="lp-up lp-lead" style={delay(0.2)}>
            승인하면 팀이 채워지고, 정원이 차면 모집이 자동으로 닫혀요.
          </p>
        </div>
        <div className="lp-up lp-col lp-card lp-visual tint" style={{ position: 'relative', ...delay(0.2) }}>
          <p className="lp-card-title">캠퍼스 중고거래 앱 · 팀원 4 / 4</p>
          {FILLS.map((f) => (
            <div key={f.name}>
              <div className="lp-meter-head">
                <span>{f.name}</span>
                <b className="lp-pop" style={{ color: '#237032', ...delay(1.5) }}>
                  충족
                </b>
              </div>
              <div className="lp-track clip">
                <div className="lp-fill" style={{ position: 'absolute', inset: 0, width: `${f.w}%`, background: '#F08C3A' }} />
                <div className="lp-bar lp-fill" style={{ position: 'absolute', inset: 0, background: '#2F9E44', ...delay(f.d) }} />
              </div>
            </div>
          ))}
          <span
            className="lp-pop"
            style={{
              position: 'absolute',
              top: -18,
              right: 20,
              padding: '10px 18px',
              borderRadius: 12,
              background: '#18212F',
              color: '#FFFFFF',
              fontSize: 15,
              fontWeight: 700,
              transform: 'rotate(-4deg)',
              ...delay(1.9),
            }}
          >
            모집 마감
          </span>
        </div>
      </div>
    </section>
  )
}

const EXTERNAL_ICON = (
  <svg aria-hidden="true" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="#1971C2" strokeWidth="2.4" strokeLinecap="square">
    <path d="M10 5H7a3 3 0 0 0-3 3v9a3 3 0 0 0 3 3h9a3 3 0 0 0 3-3v-3M13 11l8-8M14 3h7v7" />
  </svg>
)

const LINKS = [
  {
    label: 'GitHub 저장소',
    d: 0.8,
    icon: (
      <svg role="img" aria-label="GitHub" width="18" height="18" viewBox="0 0 24 24">
        <path
          fill="#1f2328"
          d="M12 .5C5.65.5.5 5.65.5 12c0 5.08 3.29 9.39 7.86 10.91.58.1.79-.25.79-.56v-2c-3.2.7-3.87-1.37-3.87-1.37-.52-1.33-1.28-1.69-1.28-1.69-1.04-.71.08-.7.08-.7 1.15.08 1.76 1.18 1.76 1.18 1.03 1.76 2.69 1.25 3.35.96.1-.74.4-1.25.73-1.54-2.55-.29-5.24-1.28-5.24-5.69 0-1.26.45-2.28 1.18-3.09-.12-.29-.51-1.46.11-3.05 0 0 .97-.31 3.17 1.18a11 11 0 0 1 5.77 0c2.2-1.49 3.17-1.18 3.17-1.18.63 1.59.23 2.76.11 3.05.74.81 1.18 1.83 1.18 3.09 0 4.42-2.69 5.39-5.26 5.68.41.36.78 1.06.78 2.14v3.17c0 .31.21.67.8.56A11.5 11.5 0 0 0 23.5 12C23.5 5.65 18.35.5 12 .5z"
        />
      </svg>
    ),
  },
  {
    label: 'Figma 디자인',
    d: 0.95,
    icon: (
      <svg role="img" aria-label="Figma" width="18" height="18" viewBox="0 0 24 24">
        <path fill="#F24E1E" d="M8 2h4v6H8a3 3 0 0 1 0-6z" />
        <path fill="#FF7262" d="M12 2h4a3 3 0 0 1 0 6h-4z" />
        <path fill="#A259FF" d="M8 8h4v6H8a3 3 0 0 1 0-6z" />
        <circle fill="#1ABCFE" cx="15" cy="11" r="3" />
        <path fill="#0ACF83" d="M8 14h4v3a3 3 0 1 1-4-3z" />
      </svg>
    ),
  },
  {
    label: 'Notion 회의록',
    d: 1.1,
    icon: (
      <svg role="img" aria-label="Notion" width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="#1f2328" strokeWidth="2" strokeLinejoin="round" strokeLinecap="round">
        <rect x="3" y="3" width="18" height="18" rx="3" />
        <path d="M8.5 17V7l7 10V7" />
      </svg>
    ),
  },
]

const WEEK = ['월', '화', '수', '목', '금', '토', '일']
// 작업 체크인은 "했다/아직" 두 가지뿐이다 (#128). 월·화·목은 체크인, 나머지는 아직
const CHECKED_IN = [0, 1, 3]
const weekColor = (i: number) => (CHECKED_IN.includes(i) ? '#1971C2' : '#E3ECF8')

const HEAT_COLORS = ['#E3ECF8', '#B9D3F5', '#74A9E6', '#1971C2']
const HEAT_TIMES = ['18시', '19시', '20시', '21시']
const HEAT = [
  [0, 1, 0, 1, 0, 2, 1],
  [1, 2, 0, 2, 1, 2, 1],
  [2, 2, 1, 3, 1, 1, 0],
  [1, 1, 0, 2, 0, 0, 0],
]
// 진행 단계 예시: 앞의 3단계 완료, 4번째(개발) 진행 중
const CURRENT_STAGE = 3

export function CollabSection({ on, index }: SectionProps & { index: number }) {
  return (
    <section data-sec={index} className={secClass(on)}>
      <div className="lp-inner">
        <div style={{ textAlign: 'center' }}>
          <p className="lp-up lp-eyebrow">STEP 3 · 협업</p>
          <h2 className="lp-up lp-h2" style={delay(0.1)}>
            팀이 꾸려지면, 협업 공간이 열려요
          </h2>
          <p className="lp-up lp-lead" style={{ margin: '18px auto 0', maxWidth: 640, fontSize: 17, ...delay(0.2) }}>
            링크 모음, 작업 체크인, 모임 시간 맞추기, 진행 단계까지 팀이 함께 쓰는 공간이에요.
          </p>
        </div>

        <div className="lp-collab">
          <div className="lp-up lp-card lp-progress" style={delay(0.25)}>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
              <p className="lp-card-title">진행 단계</p>
              <p style={{ margin: 0, fontSize: 13, color: '#868E96' }}>
                <b className="lp-num" style={{ fontSize: 24, color: '#228BE6' }}>
                  50%
                </b>{' '}
                완료
              </p>
            </div>
            <div className="lp-stages">
              {DEFAULT_STAGES.map((name, i) => {
                const state = i < CURRENT_STAGE ? 'done' : i === CURRENT_STAGE ? 'current' : 'todo'
                return (
                  <span key={name} style={{ display: 'contents' }}>
                    {i > 0 && <span className="lp-stage-link" style={{ background: i <= CURRENT_STAGE ? '#38D9A9' : '#DEE2E6' }} />}
                    <span className={`lp-pop lp-stage ${state}`} style={delay(0.8 + i * 0.15)}>
                      {state === 'done' ? `✓ ${name}` : name}
                    </span>
                  </span>
                )
              })}
            </div>
          </div>

          <div className="lp-up lp-card" style={delay(0.3)}>
            <p className="lp-card-title">링크 모음</p>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 6 }}>
              {LINKS.map((l) => (
                <div key={l.label} className="lp-pop lp-link-row" style={delay(l.d)}>
                  <span className="lp-link-icon">{l.icon}</span>
                  <span style={{ flex: 1, minWidth: 0, color: '#1971C2', fontWeight: 500 }}>{l.label}</span>
                  {EXTERNAL_ICON}
                </div>
              ))}
            </div>
            <p className="lp-note">저장소·디자인·문서를 한곳에</p>
          </div>

          <div className="lp-up lp-card" style={delay(0.42)}>
            <p className="lp-card-title">작업 체크인</p>
            <div className="lp-week">
              {WEEK.map((d, i) => (
                <div key={d} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                  <span style={{ fontSize: 11, color: '#4A5568' }}>{d}</span>
                  <span className="lp-pop lp-dot" style={{ width: 22, height: 22, background: weekColor(i), ...delay(0.9 + i * 0.1) }} />
                </div>
              ))}
            </div>
            <div className="lp-legend">
              <span>
                <span className="lp-dot" style={{ width: 9, height: 9, background: '#1971C2' }} />
                체크인
              </span>
              <span>
                <span className="lp-dot" style={{ width: 9, height: 9, background: '#E3ECF8', border: '1px solid #B9D3F5', boxSizing: 'border-box' }} />
                아직
              </span>
            </div>
            <p className="lp-note">이번 주 누가 작업했는지 확인해요</p>
          </div>

          <div className="lp-up lp-card" style={delay(0.54)}>
            <p className="lp-card-title">모임 시간 맞추기</p>
            <div style={{ display: 'flex', flexDirection: 'column', gap: 3 }}>
              <div className="lp-heat">
                <span />
                {WEEK.map((d) => (
                  <span key={d} style={d === '목' ? { fontWeight: 700, color: '#18212F' } : undefined}>
                    {d}
                  </span>
                ))}
              </div>
              {HEAT.map((row, r) => (
                <div key={HEAT_TIMES[r]} className="lp-heat">
                  <span>{HEAT_TIMES[r]}</span>
                  {row.map((v, c) => (
                    <span
                      key={c}
                      className="lp-pop"
                      style={{
                        height: 16,
                        borderRadius: 4,
                        background: HEAT_COLORS[v],
                        outline: r === 2 && c === 3 ? '2px solid #0B4F8F' : 'none',
                        outlineOffset: 1,
                        animationDelay: `${(0.8 + (r * 7 + c) * 0.025).toFixed(3)}s`,
                      }}
                    />
                  ))}
                </div>
              ))}
            </div>
            <div className="lp-legend" style={{ fontSize: 11, gap: 3 }}>
              적음
              {HEAT_COLORS.map((c) => (
                <span key={c} style={{ width: 10, height: 10, borderRadius: 2, background: c }} />
              ))}
              모두 가능
            </div>
            <p
              className="lp-pop"
              style={{ margin: 0, padding: '8px 10px', borderRadius: 10, background: '#E7F1FD', color: '#0B4F8F', fontSize: 13, fontWeight: 700, ...delay(1.7) }}
            >
              추천 · 목요일 20시, 모두 가능해요
            </p>
          </div>
        </div>
      </div>
    </section>
  )
}

const MATES = [
  { i: 'A', c: '#2F9E6E', d: 0.9 },
  { i: 'B', c: '#74A9E6', d: 1.1 },
  { i: 'C', c: '#C25E12', d: 1.3 },
  { i: '팀', c: '#1971C2', d: 1.5 },
]
// 예시 수치: 실제 시작값 36.5℃에서 출발해 그 근처까지만 올라간다
const TEMP_START = 36.5
const TEMP_TARGET = 42.7

/** 섹션이 보이면 1.5초 뒤 시작값에서 목표 온도까지 빠르게 올린다 */
function useCountUp(start: boolean, from: number, target: number, duration = 1800, wait = 1500) {
  const [value, setValue] = useState(from)
  // 움직임 줄이기 설정이면 올라가는 연출 없이 바로 목표값을 보여 준다
  const [reduced] = useState(() => window.matchMedia('(prefers-reduced-motion: reduce)').matches)
  useEffect(() => {
    if (!start || reduced) return
    let raf = 0
    const timer = window.setTimeout(() => {
      const t0 = performance.now()
      const tick = (now: number) => {
        const k = Math.min(1, (now - t0) / duration)
        setValue(from + (target - from) * (1 - Math.pow(1 - k, 3)))
        if (k < 1) raf = requestAnimationFrame(tick)
      }
      raf = requestAnimationFrame(tick)
    }, wait)
    return () => {
      clearTimeout(timer)
      cancelAnimationFrame(raf)
    }
  }, [start, reduced, from, target, duration, wait])
  return start && reduced ? target : value
}

export function WrapUpSection({ on, index }: SectionProps & { index: number }) {
  const temp = useCountUp(on, TEMP_START, TEMP_TARGET)
  const hot = temp > 40
  const color = hot ? '#D9480F' : '#E8590C'
  return (
    <section data-sec={index} className={secClass(on, 'lp-white')}>
      <div className="lp-inner lp-row">
        <div className="lp-col" style={{ flexGrow: 1.3 }}>
          <p className="lp-up lp-eyebrow">STEP 4 · 마무리</p>
          <h2 className="lp-up lp-h2" style={delay(0.1)}>
            <span className="lp-nowrap">프로젝트가 끝나면,</span>
            <br />
            <span className="lp-nowrap">함께한 팀원을 평가해요</span>
          </h2>
          <p className="lp-up lp-lead" style={delay(0.2)}>
            완료되면 팀원 모두에게 평가 요청이 가요.
            <br />
            받은 평가는 프로필의 협업 온도로 남아 다음 프로젝트로 이어져요.
          </p>
        </div>
        <div className="lp-up lp-col lp-card lp-visual tint" style={delay(0.2)}>
          <div style={{ padding: '14px 16px', borderRadius: 12, background: '#FFFFFF', border: '1px solid #D6E4FA', fontSize: 14 }}>
            <b>프로젝트 완료</b> · 함께한 팀원을 평가해 주세요
          </div>
          <div style={{ display: 'flex', gap: 14 }}>
            {MATES.map((m) => (
              <div
                key={m.i}
                style={{ position: 'relative', width: 52, height: 52, borderRadius: '50%', background: m.c, color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center', fontWeight: 700 }}
              >
                {m.i}
                <span
                  className="lp-pop"
                  style={{ position: 'absolute', right: -4, bottom: -4, width: 22, height: 22, borderRadius: '50%', background: '#2F9E44', border: '2px solid #FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center', ...delay(m.d) }}
                >
                  <svg aria-hidden="true" width="12" height="12" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" strokeWidth="3.5" strokeLinecap="round" strokeLinejoin="round">
                    <path d="M5 12l5 5L20 7" />
                  </svg>
                </span>
              </div>
            ))}
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 18, padding: '18px 22px', borderRadius: 16, background: '#FFFFFF', border: '1px solid #D6E4FA' }}>
            <div
              style={{ width: 56, height: 56, flex: 'none', borderRadius: '50%', background: hot ? '#FFE3D3' : '#FFF1E6', color, display: 'flex', alignItems: 'center', justifyContent: 'center', transition: 'all .2s' }}
            >
              <svg aria-hidden="true" width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M14 14.76V3.5a2.5 2.5 0 0 0-5 0v11.26a4.5 4.5 0 1 0 5 0z" />
              </svg>
            </div>
            <div style={{ flex: 1, minWidth: 0 }}>
              <p style={{ margin: 0, fontSize: 14, fontWeight: 700, color: '#4A5568' }}>협업 온도</p>
              <p className="lp-num" style={{ margin: '0 0 10px', fontSize: 52, fontWeight: 800, lineHeight: 1.1, letterSpacing: -1, color }}>
                {temp.toFixed(1)}
                <span style={{ fontSize: 26 }}>℃</span>
              </p>
              <div style={{ height: 12, borderRadius: 6, background: '#E3ECF8', overflow: 'hidden' }}>
                <div style={{ width: `${(temp / MAX_TEMPERATURE) * 100}%`, height: '100%', borderRadius: 6, background: color }} />
              </div>
            </div>
          </div>
        </div>
      </div>
    </section>
  )
}
