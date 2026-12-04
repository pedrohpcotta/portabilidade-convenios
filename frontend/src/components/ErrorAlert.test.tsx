import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { ApiError } from '@/api/client'
import { MENSAGENS_ERRO } from '@/lib/errorMessages'
import problem503 from '@/test/fixtures/problem-503-central-indisponivel.json'
import { ErrorAlert } from './ErrorAlert'

describe('ErrorAlert', () => {
  it('mostra a mensagem amigável, o código para suporte e a ação', () => {
    const erro = new ApiError({ ...problem503, code: 'CENTRAL_INDISPONIVEL', errors: [] })

    render(<ErrorAlert erro={erro} titulo="Não foi possível carregar" acao={<button type="button">Tentar</button>} />)

    const alerta = screen.getByRole('alert')
    expect(alerta.textContent).toContain('Não foi possível carregar')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.CENTRAL_INDISPONIVEL)
    expect(alerta.textContent).toContain(`Código para suporte: ${problem503.correlationId}`)
    expect(screen.getByRole('button', { name: 'Tentar' })).toBeTruthy()
  })

  it('erro que não é da API: mensagem genérica, sem código para suporte', () => {
    render(<ErrorAlert erro={new Error('x')} />)

    expect(screen.getByRole('alert').textContent).not.toContain('Código para suporte')
  })
})
