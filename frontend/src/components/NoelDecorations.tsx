import { useTheme } from '../lib/theme'

export function NoelDecorations() {
  const { isNoel } = useTheme()
  if (!isNoel) return null

  return (
    <div className="bm-noel-decor" aria-hidden="true" data-testid="noel-decorations">
      {/* Full-width layered winter snowdrift along the bottom edge */}
      <svg
        className="bm-noel-snowdrift"
        viewBox="0 0 1440 80"
        preserveAspectRatio="none"
        xmlns="http://www.w3.org/2000/svg"
      >
        <path
          d="M0 44 C140 16, 280 56, 440 34 C600 12, 760 48, 940 28 C1120 10, 1280 46, 1440 26 L1440 80 L0 80 Z"
          fill="var(--bm-noel-snowdrift-back)"
        />
        <path
          d="M0 54 C180 30, 340 64, 520 46 C700 28, 880 62, 1080 44 C1240 30, 1350 52, 1440 42 L1440 80 L0 80 Z"
          fill="var(--bm-noel-snowdrift)"
        />
      </svg>

      {/* Left cluster: snow-dusted pine tree + 3 wrapped Noel gift boxes */}
      <svg
        className="bm-noel-gifts-left"
        viewBox="0 0 190 122"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
      >
        {/* Small pine tree silhouette behind the gifts */}
        <polygon points="34,12 10,56 58,56" fill="var(--bm-noel-pine-dark)" />
        <polygon points="34,30 4,82 64,82" fill="var(--bm-noel-pine)" />
        <polygon points="34,54 2,108 66,108" fill="var(--bm-noel-pine-dark)" />
        {/* Pine snow caps */}
        <path d="M34 12 L24 30 Q34 36 44 30 Z" fill="var(--bm-noel-snowdrift)" />
        <path d="M34 34 L18 56 Q34 62 50 56 Z" fill="var(--bm-noel-snowdrift-back)" />
        <path d="M34 62 L16 82 Q34 88 52 82 Z" fill="var(--bm-noel-snowdrift-back)" />
        {/* Gold star on top */}
        <polygon
          points="34,2 36.5,8.5 43.5,9 38,13.5 39.8,20.2 34,16.5 28.2,20.2 30,13.5 24.5,9 31.5,8.5"
          fill="var(--bm-noel-gold)"
        />
        {/* Tiny ornaments */}
        <circle cx="25" cy="52" r="3" fill="var(--bm-noel-berry)" />
        <circle cx="43" cy="68" r="3" fill="var(--bm-noel-gold-light)" />
        <circle cx="21" cy="84" r="2.8" fill="var(--bm-noel-gold)" />

        {/* Gift 1: Tall pine-green box with gold ribbon & bow */}
        <rect x="46" y="48" width="52" height="62" rx="4" fill="var(--bm-noel-pine)" />
        <rect x="42" y="41" width="60" height="12" rx="3" fill="var(--bm-noel-pine-dark)" />
        <rect x="67" y="41" width="10" height="69" fill="var(--bm-noel-gold)" />
        <rect x="46" y="72" width="52" height="8" fill="var(--bm-noel-gold)" />
        <ellipse cx="64" cy="37" rx="9" ry="5.5" transform="rotate(-22 64 37)" fill="var(--bm-noel-gold-light)" />
        <ellipse cx="80" cy="37" rx="9" ry="5.5" transform="rotate(22 80 37)" fill="var(--bm-noel-gold-light)" />
        <circle cx="72" cy="39" r="4.5" fill="var(--bm-noel-gold)" />

        {/* Gift 2: Medium berry-red box with white ribbon & bow */}
        <rect x="92" y="66" width="50" height="44" rx="4" fill="var(--bm-noel-berry)" />
        <rect x="88" y="59" width="58" height="11" rx="3" fill="var(--bm-noel-berry-dark)" />
        <rect x="112" y="59" width="9" height="51" fill="var(--bm-noel-snowdrift)" />
        <rect x="92" y="83" width="50" height="7" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="110" cy="55" rx="8" ry="4.8" transform="rotate(-24 110 55)" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="123" cy="55" rx="8" ry="4.8" transform="rotate(24 123 55)" fill="var(--bm-noel-snowdrift)" />
        <circle cx="116.5" cy="57" r="4" fill="var(--bm-noel-frost)" />

        {/* Gift 3: Small warm-gold box with pine-green ribbon & bow */}
        <rect x="136" y="80" width="38" height="30" rx="3.5" fill="var(--bm-noel-gold)" />
        <rect x="133" y="74" width="44" height="9" rx="2.5" fill="var(--bm-noel-gold-light)" />
        <rect x="151.5" y="74" width="7" height="36" fill="var(--bm-noel-pine)" />
        <rect x="136" y="92" width="38" height="6" fill="var(--bm-noel-pine)" />
        <ellipse cx="149" cy="70.5" rx="6.5" ry="4" transform="rotate(-22 149 70.5)" fill="var(--bm-noel-pine)" />
        <ellipse cx="161" cy="70.5" rx="6.5" ry="4" transform="rotate(22 161 70.5)" fill="var(--bm-noel-pine)" />
        <circle cx="155" cy="72" r="3.3" fill="var(--bm-noel-pine-dark)" />

        {/* Soft snow puffs grounding the base */}
        <ellipse cx="32" cy="112" rx="30" ry="10" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="88" cy="114" rx="44" ry="10" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="150" cy="113" rx="36" ry="9" fill="var(--bm-noel-snowdrift)" />
      </svg>

      {/* Right cluster: 2 smaller gift boxes placed clearly to the left of the floating chat button */}
      <svg
        className="bm-noel-gifts-right"
        viewBox="0 0 116 78"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
      >
        {/* Gift 1: Berry-red box with gold ribbon */}
        <rect x="14" y="30" width="46" height="38" rx="3.5" fill="var(--bm-noel-berry)" />
        <rect x="10" y="23" width="54" height="10" rx="2.5" fill="var(--bm-noel-berry-dark)" />
        <rect x="33" y="23" width="8" height="45" fill="var(--bm-noel-gold-light)" />
        <rect x="14" y="45" width="46" height="6" fill="var(--bm-noel-gold-light)" />
        <ellipse cx="30" cy="19.5" rx="7.5" ry="4.5" transform="rotate(-22 30 19.5)" fill="var(--bm-noel-gold-light)" />
        <ellipse cx="44" cy="19.5" rx="7.5" ry="4.5" transform="rotate(22 44 19.5)" fill="var(--bm-noel-gold-light)" />
        <circle cx="37" cy="21" r="3.6" fill="var(--bm-noel-gold)" />

        {/* Gift 2: Pine-green small box with white ribbon */}
        <rect x="56" y="40" width="42" height="28" rx="3.5" fill="var(--bm-noel-pine)" />
        <rect x="53" y="34" width="48" height="9" rx="2.5" fill="var(--bm-noel-pine-dark)" />
        <rect x="73.5" y="34" width="7" height="34" fill="var(--bm-noel-snowdrift)" />
        <rect x="56" y="51" width="42" height="5.5" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="71" cy="30.5" rx="6.5" ry="3.8" transform="rotate(-24 71 30.5)" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="83" cy="30.5" rx="6.5" ry="3.8" transform="rotate(24 83 30.5)" fill="var(--bm-noel-snowdrift)" />
        <circle cx="77" cy="32" r="3.2" fill="var(--bm-noel-frost)" />

        {/* Grounding snow puffs */}
        <ellipse cx="36" cy="70" rx="30" ry="8" fill="var(--bm-noel-snowdrift)" />
        <ellipse cx="82" cy="71" rx="28" ry="8" fill="var(--bm-noel-snowdrift)" />
      </svg>
    </div>
  )
}
