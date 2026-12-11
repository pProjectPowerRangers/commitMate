// 기술 레벨(1~4) 문구. 기획서 상세 설계 "경험 레벨" 표와 같은 문구다.
// 레벨은 "얼마나 잘하나"가 아니라 "무엇을 해 봤나"로 고르게 해서 사람마다 기준이 달라지지 않게 한다.
export const LEVEL_LABELS: Record<number, string> = {
    1: '강의나 튜토리얼로 학습해 봤다',
    2: '개인 프로젝트에서 사용해 봤다',
    3: '팀 프로젝트에서 이 기술로 맡은 부분을 구현했다',
    4: '배포·운영까지 해 봤거나 다른 사람에게 설명할 수 있다',
}

/** 레벨 선택 칸(Select)용 선택지. Mantine Select는 값이 문자열이라 String으로 바꾼다 */
export const LEVEL_OPTIONS = [1, 2, 3, 4].map((level) => ({
    value: String(level),
    label: `Lv.${level} · ${LEVEL_LABELS[level]}`,
}))