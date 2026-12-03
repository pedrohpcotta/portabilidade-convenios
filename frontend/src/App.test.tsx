import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import App from './App'

describe('App', () => {
  it('deve renderizar o título da plataforma', () => {
    render(<App />)

    expect(
      screen.getByRole('heading', { name: 'Plataforma de Portabilidade de Convênios' }),
    ).not.toBeNull()
  })
})
