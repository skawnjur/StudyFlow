// StudyFlow logo mark: indigo rounded square with a small calendar glyph.
export default function Logo({ size = 32 }) {
  return (
    <span className="logo-mark" style={{ width: size, height: size }} aria-hidden="true">
      <svg width={size * 0.55} height={size * 0.55} viewBox="0 0 16 16" fill="none">
        <rect x="1" y="2.5" width="14" height="12" rx="2.5" fill="#fff" />
        <rect x="1" y="2.5" width="14" height="3.5" rx="1.75" fill="#C7D2FE" />
        <circle cx="5" cy="9.5" r="1" fill="#4F46E5" />
        <circle cx="8" cy="9.5" r="1" fill="#4F46E5" />
        <circle cx="11" cy="9.5" r="1" fill="#4F46E5" />
      </svg>
    </span>
  )
}
