import { cleanup } from '@testing-library/react'
import { toast } from 'sonner'
import { afterAll, afterEach, beforeAll } from 'vitest'
import { server } from './server'

// jsdom não implementa ResizeObserver, usado pelo Checkbox do Radix (useSize). Sem layout real, basta não fazer nada.
globalThis.ResizeObserver ??= class {
  observe() {}
  unobserve() {}
  disconnect() {}
}

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))

// Sem `globals: true` no Vitest, o RTL não registra o cleanup sozinho.
afterEach(() => {
  cleanup()
  toast.dismiss() // o store de toasts do sonner é global entre testes
  server.resetHandlers()
})

afterAll(() => server.close())
