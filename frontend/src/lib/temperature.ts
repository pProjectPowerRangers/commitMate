// 협업 온도 표시 도우미 (B-8). 처음 36.5℃, 0~99℃ 사이.

export const MAX_TEMPERATURE = 99

/** 온도 → 색. 낮을수록 차갑게, 높을수록 따뜻하게 (36.5 근처는 보통) */
export function temperatureColor(value: number): string {
  if (value < 30) return 'blue'
  if (value < 36.5) return 'cyan'
  if (value < 40) return 'teal'
  if (value < 50) return 'orange'
  return 'red'
}

/** "36.5℃" (서버가 소수 첫째 자리까지 준다) */
export function formatTemperature(value: number): string {
  return `${value.toFixed(1)}℃`
}
