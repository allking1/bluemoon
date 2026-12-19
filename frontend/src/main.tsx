import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router'
import './i18n'
import './styles/tokens.css'
import './styles/base.css'
import { router } from './app/router'
import { AuthProvider } from './auth/AuthProvider'
import { NoelDecorations } from './components/NoelDecorations'
import { SnowfallOverlay } from './components/SnowfallOverlay'
import { initTheme } from './lib/theme'
import { ThemeProvider } from './lib/ThemeProvider'

initTheme()

const root = document.getElementById('root')
if (!root) throw new Error('Thiếu phần tử #root trong index.html')

createRoot(root).render(
  <StrictMode>
    <ThemeProvider>
      <AuthProvider>
        <RouterProvider router={router} />
        <SnowfallOverlay />
        <NoelDecorations />
      </AuthProvider>
    </ThemeProvider>
  </StrictMode>,
)
