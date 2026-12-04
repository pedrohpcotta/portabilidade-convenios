import { QueryClientProvider, useMutation, useQuery } from '@tanstack/react-query'
import { render, renderHook, screen, waitFor } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import type { ReactNode } from 'react'
import { toast, Toaster } from 'sonner'
import { describe, expect, it, vi } from 'vitest'
import problem403 from '@/test/fixtures/problem-403-autorizacao-ausente.json'
import problem503 from '@/test/fixtures/problem-503-central-indisponivel.json'
import { problema, url } from '@/test/handlers'
import { server } from '@/test/server'
import { MENSAGENS_ERRO } from '@/lib/errorMessages'
import { ApiError, apiFetch } from './client'
import { criarQueryClient, deveRepetir } from './queryClient'

/** Conta as chamadas a /convenios respondendo sempre com `resposta`. */
function contarChamadas(resposta: () => Response) {
  const contagem = { n: 0 }
  server.use(
    http.get(url('/convenios'), () => {
      contagem.n++
      return resposta()
    }),
  )
  return contagem
}

function consultar() {
  const queryClient = criarQueryClient({ retryDelay: 0 })
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
  )
  return renderHook(() => useQuery({ queryKey: ['teste'], queryFn: () => apiFetch('/convenios') }), { wrapper })
}

describe('política de retry do QueryClient', () => {
  it('503 é repetido 2 vezes (3 chamadas) e depois vira erro', async () => {
    const chamadas = contarChamadas(() => problema(problem503))

    const { result } = consultar()

    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(chamadas.n).toBe(3)
    expect((result.current.error as ApiError).code).toBe('CENTRAL_INDISPONIVEL')
  })

  it('erro de rede é repetido 2 vezes', async () => {
    const chamadas = contarChamadas(() => HttpResponse.error())

    const { result } = consultar()

    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(chamadas.n).toBe(3)
  })

  it.each([
    ['403', () => problema(problem403)],
    ['404', () => problema({ ...problem403, status: 404, code: 'OPERACAO_NAO_ENCONTRADA' })],
  ])('%s não é repetido', async (_s, resposta) => {
    const chamadas = contarChamadas(resposta)

    const { result } = consultar()

    await waitFor(() => expect(result.current.isError).toBe(true))
    expect(chamadas.n).toBe(1)
  })

  it('503 que se recupera no retry vira sucesso', async () => {
    let n = 0
    server.use(
      http.get(url('/convenios'), () => (++n === 1 ? problema(problem503) : HttpResponse.json([]))),
    )

    const { result } = consultar()

    await waitFor(() => expect(result.current.isSuccess).toBe(true))
    expect(n).toBe(2)
  })

  it('deveRepetir: 4xx nunca; 5xx, rede e erro desconhecido até 2 vezes', () => {
    const erro = (status: number) =>
      new ApiError({ status, code: undefined, title: '', detail: undefined, correlationId: '', errors: [] })
    expect(deveRepetir(0, erro(400))).toBe(false)
    expect(deveRepetir(0, erro(499))).toBe(false)
    expect(deveRepetir(0, erro(500))).toBe(true)
    expect(deveRepetir(1, erro(0))).toBe(true)
    expect(deveRepetir(2, erro(503))).toBe(false)
    expect(deveRepetir(0, new Error('x'))).toBe(true)
  })
})

describe('toast global de erro de mutation', () => {
  function mutar(meta?: { erroTratadoLocalmente?: boolean }) {
    server.use(http.post(url('/autorizacoes'), () => problema(problem503)))
    const queryClient = criarQueryClient({ retryDelay: 0 })
    function Comp() {
      const m = useMutation({ mutationFn: () => apiFetch('/autorizacoes', { method: 'POST', corpo: {} }), meta })
      return (
        <button type="button" onClick={() => m.mutate()}>
          {m.isError ? 'falhou' : 'enviar'}
        </button>
      )
    }
    render(
      <QueryClientProvider client={queryClient}>
        <Comp />
        <Toaster />
      </QueryClientProvider>,
    )
    screen.getByRole('button').click()
  }

  it('mutation sem tratamento local mostra a mensagem amigável num toast', async () => {
    mutar()

    expect(await screen.findByText(MENSAGENS_ERRO.CENTRAL_INDISPONIVEL)).toBeTruthy()
  })

  it('mutation tratada na tela não gera toast', async () => {
    const toastErro = vi.spyOn(toast, 'error')
    mutar({ erroTratadoLocalmente: true })

    await screen.findByText('falhou')
    expect(toastErro).not.toHaveBeenCalled()
    toastErro.mockRestore()
  })
})
