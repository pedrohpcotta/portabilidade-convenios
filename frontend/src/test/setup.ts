import { cleanup } from '@testing-library/react'
import { afterAll, afterEach, beforeAll } from 'vitest'
import { server } from './server'

beforeAll(() => server.listen({ onUnhandledFrame: 'error' }))

// Sem `globals: true` no Vitest, o RTL não registra o cleanup sozinho.
afterEach(() => {
  cleanup()
  server.resetHandlers()
})

afterAll(() => server.close())
