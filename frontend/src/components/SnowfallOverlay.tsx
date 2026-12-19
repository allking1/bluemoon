import { useEffect, useRef, useState } from 'react'
import { useTheme } from '../lib/theme'

type ParticleKind = 'dot' | 'puff' | 'crystal' | 'gift'

type NoelPalette = {
  pine: string
  pineDark: string
  berry: string
  berryDark: string
  gold: string
  goldLight: string
  snowdrift: string
  frost: string
}

type Particle = {
  kind: ParticleKind
  variant: 0 | 1 | 2
  x: number
  y: number
  size: number
  speedY: number
  driftAmp: number
  driftFreq: number
  phase: number
  rotation: number
  rotSpeed: number
  tiltFreq: number
  alpha: number
}

function readNoelPalette(): NoelPalette {
  const styles = window.getComputedStyle(document.documentElement)
  const get = (name: string) => styles.getPropertyValue(name).trim()
  return {
    pine: get('--bm-noel-pine') || 'rgb(25, 122, 86)',
    pineDark: get('--bm-noel-pine-dark') || 'rgb(17, 92, 64)',
    berry: get('--bm-noel-berry') || 'rgb(200, 41, 54)',
    berryDark: get('--bm-noel-berry-dark') || 'rgb(158, 28, 40)',
    gold: get('--bm-noel-gold') || 'rgb(224, 170, 62)',
    goldLight: get('--bm-noel-gold-light') || 'rgb(243, 206, 116)',
    snowdrift: get('--bm-noel-snowdrift') || 'rgb(255, 255, 255)',
    frost: get('--bm-noel-frost') || 'rgb(216, 236, 248)',
  }
}

function buildKindList(total: number): ParticleKind[] {
  const giftCount = Math.max(1, Math.round(total * 0.09))
  const crystalCount = Math.round(total * 0.31)
  const puffCount = Math.round(total * 0.32)
  const dotCount = Math.max(0, total - giftCount - crystalCount - puffCount)

  const kinds: ParticleKind[] = []
  for (let i = 0; i < giftCount; i++) kinds.push('gift')
  for (let i = 0; i < crystalCount; i++) kinds.push('crystal')
  for (let i = 0; i < puffCount; i++) kinds.push('puff')
  for (let i = 0; i < dotCount; i++) kinds.push('dot')
  return kinds
}

function createParticle(
  kind: ParticleKind,
  variant: 0 | 1 | 2,
  width: number,
  height: number,
  scatterY: boolean,
): Particle {
  const isMobile = width < 720
  let size: number
  let speedY: number
  let driftAmp: number
  let alpha: number
  let rotSpeed = 0

  if (kind === 'gift') {
    size = isMobile ? 15 + Math.random() * 7 : 20 + Math.random() * 10
    speedY = 32 + Math.random() * 20
    driftAmp = 16 + Math.random() * 16
    alpha = 0.96
  } else if (kind === 'crystal') {
    size = isMobile ? 8 + Math.random() * 6 : 10.5 + Math.random() * 8
    speedY = 36 + Math.random() * 24
    driftAmp = 22 + Math.random() * 18
    alpha = 0.96 + Math.random() * 0.04
    rotSpeed = (Math.random() - 0.5) * 0.65
  } else if (kind === 'puff') {
    size = isMobile ? 3.8 + Math.random() * 2.4 : 4.5 + Math.random() * 3.3
    speedY = 30 + Math.random() * 20
    driftAmp = 18 + Math.random() * 14
    alpha = 0.92 + Math.random() * 0.06
  } else {
    size = 2.2 + Math.random() * 2.0
    speedY = 22 + Math.random() * 16
    driftAmp = 12 + Math.random() * 12
    alpha = 0.92
  }

  return {
    kind,
    variant,
    x: Math.random() * width,
    y: scatterY ? Math.random() * height : -size - 16 - Math.random() * 48,
    size,
    speedY,
    driftAmp,
    driftFreq: 0.42 + Math.random() * 0.52,
    phase: Math.random() * Math.PI * 2,
    rotation: kind === 'crystal' ? Math.random() * Math.PI * 2 : 0,
    rotSpeed,
    tiltFreq: 0.8 + Math.random() * 0.7,
    alpha,
  }
}

function traceCrystalPath(ctx: CanvasRenderingContext2D, r: number) {
  ctx.beginPath()
  // Inner hexagon connecting the 6 arms
  const hexR = r * 0.26
  for (let i = 0; i < 6; i++) {
    const angle = (Math.PI / 3) * i - Math.PI / 2
    const hx = Math.cos(angle) * hexR
    const hy = Math.sin(angle) * hexR
    if (i === 0) ctx.moveTo(hx, hy)
    else ctx.lineTo(hx, hy)
  }
  ctx.closePath()

  // 6 symmetric arms with inner and outer V-branches
  for (let i = 0; i < 6; i++) {
    ctx.save()
    ctx.rotate((Math.PI / 3) * i)

    ctx.moveTo(0, 0)
    ctx.lineTo(0, -r)

    // Inner V-branch
    ctx.moveTo(0, -r * 0.44)
    ctx.lineTo(r * 0.24, -r * 0.62)
    ctx.moveTo(0, -r * 0.44)
    ctx.lineTo(-r * 0.24, -r * 0.62)

    // Outer V-branch
    ctx.moveTo(0, -r * 0.72)
    ctx.lineTo(r * 0.22, -r * 0.88)
    ctx.moveTo(0, -r * 0.72)
    ctx.lineTo(-r * 0.22, -r * 0.88)

    ctx.restore()
  }
}

function drawCrystal(ctx: CanvasRenderingContext2D, r: number, alpha: number) {
  ctx.lineCap = 'round'
  ctx.lineJoin = 'round'

  // Pass 1: subtle slate-blue contrast halo so every branch reads sharply on light sky
  ctx.save()
  ctx.shadowColor = 'rgba(20, 74, 108, 0.26)'
  ctx.shadowBlur = 3
  ctx.strokeStyle = 'rgba(28, 86, 122, 0.30)'
  ctx.lineWidth = Math.max(2.6, r * 0.25)
  traceCrystalPath(ctx, r)
  ctx.stroke()
  ctx.restore()

  // Pass 2: crisp snow-white core
  ctx.shadowBlur = 0
  ctx.strokeStyle = `rgba(255, 255, 255, ${Math.min(0.98, alpha).toFixed(2)})`
  ctx.lineWidth = Math.max(1.5, r * 0.14)
  traceCrystalPath(ctx, r)
  ctx.stroke()

  // Bright center dot
  ctx.beginPath()
  ctx.arc(0, 0, Math.max(1.2, r * 0.16), 0, Math.PI * 2)
  ctx.fillStyle = 'rgba(255, 255, 255, 0.98)'
  ctx.fill()
}

function roundRectPath(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
  const rad = Math.min(r, w / 2, h / 2)
  ctx.beginPath()
  ctx.moveTo(x + rad, y)
  ctx.lineTo(x + w - rad, y)
  ctx.quadraticCurveTo(x + w, y, x + w, y + rad)
  ctx.lineTo(x + w, y + h - rad)
  ctx.quadraticCurveTo(x + w, y + h, x + w - rad, y + h)
  ctx.lineTo(x + rad, y + h)
  ctx.quadraticCurveTo(x, y + h, x, y + h - rad)
  ctx.lineTo(x, y + rad)
  ctx.quadraticCurveTo(x, y, x + rad, y)
  ctx.closePath()
}

function drawGiftBox(
  ctx: CanvasRenderingContext2D,
  size: number,
  variant: 0 | 1 | 2,
  palette: NoelPalette,
) {
  const bodyColor = variant === 0 ? palette.berry : variant === 1 ? palette.pine : palette.gold
  const lidColor = variant === 0 ? palette.berryDark : variant === 1 ? palette.pineDark : palette.goldLight
  const ribbonColor = variant === 0 ? palette.snowdrift : variant === 1 ? palette.gold : palette.berry
  const bowColor = variant === 0 ? palette.snowdrift : variant === 1 ? palette.goldLight : palette.berry
  const knotColor = variant === 0 ? palette.frost : variant === 1 ? palette.gold : palette.berryDark

  const boxW = size * 0.88
  const boxH = size * 0.72
  const boxX = -boxW / 2
  const boxY = -boxH * 0.42
  const lidW = size
  const lidH = size * 0.24
  const lidX = -lidW / 2
  const lidY = boxY - lidH * 0.55
  const ribbonW = Math.max(3, size * 0.17)

  // Soft outer shadow + crisp white rim around the box silhouette
  ctx.save()
  ctx.shadowColor = 'rgba(15, 61, 46, 0.22)'
  ctx.shadowBlur = 5
  ctx.shadowOffsetY = 2

  roundRectPath(ctx, boxX, boxY, boxW, boxH, size * 0.1)
  ctx.fillStyle = bodyColor
  ctx.fill()
  ctx.restore()

  // Crisp subtle white outer rim on body
  roundRectPath(ctx, boxX, boxY, boxW, boxH, size * 0.1)
  ctx.lineWidth = 1
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.45)'
  ctx.stroke()

  // Horizontal & vertical cross ribbons on box body
  ctx.fillStyle = ribbonColor
  ctx.fillRect(boxX, boxY + boxH * 0.42 - ribbonW * 0.42, boxW, ribbonW * 0.84)
  ctx.fillRect(-ribbonW / 2, boxY, ribbonW, boxH)

  // Thin shadow line underneath the overhanging lid
  ctx.fillStyle = 'rgba(15, 61, 46, 0.18)'
  ctx.fillRect(boxX, lidY + lidH, boxW, Math.max(1.2, size * 0.06))

  // Overhanging lid
  roundRectPath(ctx, lidX, lidY, lidW, lidH, size * 0.08)
  ctx.fillStyle = lidColor
  ctx.fill()
  ctx.lineWidth = 1
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.45)'
  ctx.stroke()

  // Vertical ribbon across the lid
  ctx.fillStyle = ribbonColor
  ctx.fillRect(-ribbonW / 2, lidY, ribbonW, lidH)

  // Two angled bow loops on top of lid
  const bowY = lidY - size * 0.06
  const loopRx = size * 0.18
  const loopRy = size * 0.11

  ctx.fillStyle = bowColor
  ctx.save()
  ctx.translate(-size * 0.14, bowY)
  ctx.rotate(-0.42)
  ctx.beginPath()
  ctx.ellipse(0, 0, loopRx, loopRy, 0, 0, Math.PI * 2)
  ctx.fill()
  ctx.lineWidth = 0.8
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.45)'
  ctx.stroke()
  ctx.restore()

  ctx.save()
  ctx.translate(size * 0.14, bowY)
  ctx.rotate(0.42)
  ctx.beginPath()
  ctx.ellipse(0, 0, loopRx, loopRy, 0, 0, Math.PI * 2)
  ctx.fill()
  ctx.lineWidth = 0.8
  ctx.strokeStyle = 'rgba(255, 255, 255, 0.45)'
  ctx.stroke()
  ctx.restore()

  // Bow center knot
  ctx.beginPath()
  ctx.arc(0, lidY, Math.max(2, size * 0.095), 0, Math.PI * 2)
  ctx.fillStyle = knotColor
  ctx.fill()
}

function drawParticle(
  ctx: CanvasRenderingContext2D,
  particle: Particle,
  palette: NoelPalette,
) {
  ctx.save()
  ctx.translate(particle.x, particle.y)
  ctx.globalAlpha = particle.alpha

  if (particle.kind === 'gift') {
    ctx.rotate(particle.rotation)
    drawGiftBox(ctx, particle.size, particle.variant, palette)
  } else if (particle.kind === 'crystal') {
    ctx.rotate(particle.rotation)
    drawCrystal(ctx, particle.size, particle.alpha)
  } else if (particle.kind === 'puff') {
    ctx.shadowColor = 'rgba(22, 80, 114, 0.26)'
    ctx.shadowBlur = 3
    const grad = ctx.createRadialGradient(0, 0, particle.size * 0.12, 0, 0, particle.size)
    grad.addColorStop(0, 'rgba(255, 255, 255, 0.98)')
    grad.addColorStop(1, 'rgba(255, 255, 255, 0.78)')
    ctx.beginPath()
    ctx.arc(0, 0, particle.size, 0, Math.PI * 2)
    ctx.fillStyle = grad
    ctx.fill()
  } else {
    ctx.shadowColor = 'rgba(22, 80, 114, 0.22)'
    ctx.shadowBlur = 2
    ctx.beginPath()
    ctx.arc(0, 0, particle.size, 0, Math.PI * 2)
    ctx.fillStyle = 'rgba(255, 255, 255, 0.92)'
    ctx.fill()
  }

  ctx.restore()
}

export function SnowfallOverlay() {
  const { isNoel } = useTheme()
  const canvasRef = useRef<HTMLCanvasElement | null>(null)
  const [reducedMotion, setReducedMotion] = useState(() =>
    typeof window !== 'undefined' ? window.matchMedia('(prefers-reduced-motion: reduce)').matches : false,
  )

  useEffect(() => {
    const media = window.matchMedia('(prefers-reduced-motion: reduce)')
    const onChange = () => setReducedMotion(media.matches)
    onChange()
    media.addEventListener('change', onChange)
    return () => media.removeEventListener('change', onChange)
  }, [])

  useEffect(() => {
    if (!isNoel) return
    const canvas = canvasRef.current
    if (!canvas) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return

    const palette = readNoelPalette()
    let width = 0
    let height = 0
    let particles: Particle[] = []
    let rafId = 0
    let lastTime = 0
    let elapsed = 0

    const initParticles = (targetCount: number) => {
      const kinds = buildKindList(targetCount)
      let giftIdx = 0
      particles = kinds.map((kind) => {
        const variant = (kind === 'gift' ? giftIdx++ % 3 : 0) as 0 | 1 | 2
        return createParticle(kind, variant, width, height, true)
      })
      const giftCount = kinds.filter((k) => k === 'gift').length
      canvas.dataset.giftCount = String(giftCount)
      canvas.dataset.particleCount = String(particles.length)
    }

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      width = window.innerWidth
      height = window.innerHeight
      canvas.width = Math.floor(width * dpr)
      canvas.height = Math.floor(height * dpr)
      canvas.style.width = `${width}px`
      canvas.style.height = `${height}px`
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)

      const targetCount = width < 720 ? 72 : 155
      if (particles.length !== targetCount) {
        initParticles(targetCount)
      }
    }

    const renderStaticFrame = () => {
      ctx.clearRect(0, 0, width, height)
      for (const particle of particles) {
        if (particle.kind === 'gift') {
          particle.rotation = Math.sin(particle.phase) * 0.2
        }
        drawParticle(ctx, particle, palette)
      }
    }

    const tick = (now: number) => {
      if (document.hidden) {
        lastTime = now
        rafId = window.requestAnimationFrame(tick)
        return
      }
      const dt = lastTime === 0 ? 0.016 : Math.min((now - lastTime) / 1000, 0.05)
      lastTime = now
      elapsed += dt

      ctx.clearRect(0, 0, width, height)
      for (const particle of particles) {
        particle.y += particle.speedY * dt
        particle.x += Math.sin(elapsed * particle.driftFreq + particle.phase) * particle.driftAmp * dt

        if (particle.kind === 'gift') {
          particle.rotation = Math.sin(elapsed * particle.tiltFreq + particle.phase) * 0.28
        } else if (particle.kind === 'crystal') {
          particle.rotation += particle.rotSpeed * dt
        }

        const margin = particle.size + 18
        if (particle.y > height + margin) {
          const reset = createParticle(particle.kind, particle.variant, width, height, false)
          Object.assign(particle, reset)
        } else if (particle.x < -margin) {
          particle.x = width + particle.size
        } else if (particle.x > width + margin) {
          particle.x = -particle.size
        }

        drawParticle(ctx, particle, palette)
      }
      rafId = window.requestAnimationFrame(tick)
    }

    const onVisibilityChange = () => {
      if (!document.hidden) lastTime = 0
    }

    resize()
    window.addEventListener('resize', resize)
    document.addEventListener('visibilitychange', onVisibilityChange)

    if (reducedMotion) {
      renderStaticFrame()
    } else {
      rafId = window.requestAnimationFrame(tick)
    }

    return () => {
      window.removeEventListener('resize', resize)
      document.removeEventListener('visibilitychange', onVisibilityChange)
      if (rafId) window.cancelAnimationFrame(rafId)
    }
  }, [isNoel, reducedMotion])

  if (!isNoel) return null

  return (
    <canvas
      ref={canvasRef}
      className="bm-snowfall"
      aria-hidden="true"
      data-testid="snowfall-canvas"
      data-reduced-motion={reducedMotion ? 'true' : 'false'}
    />
  )
}
