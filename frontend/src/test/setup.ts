import { cleanup } from '@testing-library/react'
import { afterEach } from 'vitest'

// Sem `globals: true` no Vitest, o RTL não registra o cleanup sozinho.
afterEach(() => {
  cleanup()
})
