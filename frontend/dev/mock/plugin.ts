// CHỈ DÙNG CHO DEV. Plugin Vite gắn mock API cho các module backend chưa merge vào main.
// Request khớp module đang mock được trả lời ngay trong dev server; mọi request /api khác vẫn qua proxy
// tới backend thật. Chọn module bằng biến MOCK_MODULES (xem frontend/README.md).
import { resolve } from 'node:path'
import type { Plugin } from 'vite'
import { billingRoutes } from './billing.ts'
import { collectionRoutes } from './collection.ts'
import { contributionRoutes } from './contribution.ts'
import { createHandler, type ModuleName, type Route } from './http.ts'
import { notificationRoutes } from './notification.ts'
import { Store } from './store.ts'

export const ALL_MOCK_MODULES: readonly ModuleName[] = ['billing', 'collection', 'contribution', 'notification']

/** "all" (mặc định), "none", hoặc danh sách cách nhau bởi dấu phẩy, vd "billing,collection". */
export function parseMockModules(value: string | undefined): ModuleName[] {
  const text = (value ?? 'all').trim().toLowerCase()
  if (text === 'all' || text === '') return [...ALL_MOCK_MODULES]
  if (text === 'none') return []
  const names = text.split(',').map((name) => name.trim())
  const unknown = names.filter((name) => !ALL_MOCK_MODULES.includes(name as ModuleName))
  if (unknown.length > 0) throw new Error(`MOCK_MODULES có module không hỗ trợ: ${unknown.join(', ')}`)
  return names as ModuleName[]
}

export function mockApi(options: { modules: readonly ModuleName[]; backendUrl: string }): Plugin {
  let handler: ReturnType<typeof createHandler> | null = null
  return {
    name: 'bluemoon-mock-api',
    apply: 'serve',
    configResolved(config) {
      if (options.modules.length === 0) return
      // Ghi nhận tiền chỉ phân bổ được vào hóa đơn/đợt do chính mock quản lý.
      if (options.modules.includes('collection') && !(options.modules.includes('billing') && options.modules.includes('contribution'))) {
        config.logger.warn('[mock] collection cần mock billing và contribution để phân bổ tiền.')
      }
      const store = new Store(resolve(config.root, 'dev/mock/.data/state.json'))
      const routes: Route[] = []
      if (options.modules.includes('billing')) routes.push(...billingRoutes(store))
      if (options.modules.includes('collection')) routes.push(...collectionRoutes(store))
      if (options.modules.includes('contribution')) routes.push(...contributionRoutes(store))
      if (options.modules.includes('notification')) routes.push(...notificationRoutes(store))
      handler = createHandler(routes, options.backendUrl)
      config.logger.info(`[mock] API giả cho: ${options.modules.join(', ')}. Còn lại chuyển tới ${options.backendUrl}.`)
    },
    configureServer(server) {
      if (handler) server.middlewares.use(handler)
    },
  }
}
