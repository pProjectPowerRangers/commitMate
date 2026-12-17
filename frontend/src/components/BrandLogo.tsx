import logo1x from '../assets/logo/commitmate-logo-1x.png'
import logo2x from '../assets/logo/commitmate-logo-2x.png'
import logo3x from '../assets/logo/commitmate-logo-3x.png'

/**
 * CommitMate 워드마크 로고(높이 28px).
 * 화면 배율(레티나 등)에 맞춰 브라우저가 1x/2x/3x 중 하나를 골라 받는다.
 * 글자 대신 이미지라서 화면 읽기 프로그램용 alt를 꼭 둔다.
 */
export function BrandLogo({ height = 28 }: { height?: number }) {
  return (
    <img
      src={logo1x}
      srcSet={`${logo1x} 1x, ${logo2x} 2x, ${logo3x} 3x`}
      height={height}
      alt="CommitMate"
      style={{ display: 'block', width: 'auto' }}
    />
  )
}
