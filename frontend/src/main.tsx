import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { RouterProvider } from 'react-router'
import './i18n'
import './styles/tokens.css'
import './styles/base.css'
import { router } from './app/router'
import { AuthProvider } from './auth/AuthProvider'

const root = document.getElementById('root')
if (!root) throw new Error('Thiếu phần tử #root trong index.html')

createRoot(root).render(
  <StrictMode>
    <AuthProvider>
      <RouterProvider router={router} />
    </AuthProvider>
  </StrictMode>,
)
