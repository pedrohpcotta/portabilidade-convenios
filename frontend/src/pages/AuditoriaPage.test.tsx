import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MENSAGENS_ERRO } from '@/lib/errorMessages'
import { formatarMoeda } from '@/lib/format'
import pagina from '@/test/fixtures/operacoes-pagina.json'
import { url } from '@/test/handlers'
import { renderizarRota } from '@/test/render'
import { server } from '@/test/server'

const normal = (s: string | null | undefined) => (s ?? '').replace(/\u00a0/g, ' ')

/** GET /operacoes: guarda os query params de cada pedido. */
function listagem(resposta: () => Response = () => HttpResponse.json(pagina)) {
  const pedidos: URLSearchParams[] = []
  server.use(
    http.get(url('/operacoes'), ({ request }) => {
      pedidos.push(new URL(request.url).searchParams)
      return resposta()
    }),
  )
  return pedidos
}

const linhas = () => within(screen.getByRole('table')).getAllByRole('row').slice(1)

afterEach(() => vi.useRealTimers())

describe('Auditoria — tabela', () => {
  it('mostra as colunas do CA-08.2 para cada operação e a paginação', async () => {
    const pedidos = listagem()
    renderizarRota('/auditoria')

    await waitFor(() => expect(linhas()).toHaveLength(pagina.content.length))
    const primeira = pagina.content[0]
    const texto = normal(linhas()[0].textContent)
    expect(texto).toContain(primeira.beneficiarioId)
    expect(texto).toContain(normal(formatarMoeda(primeira.valorTotal)))
    expect(texto).toContain('Solicitada') // rótulo interno
    expect(linhas()[0].querySelector('[data-slot="badge"]')?.textContent).toBe('Pendente')
    expect(screen.getByText(`Página 1 de ${pagina.totalPages} · ${pagina.totalElements} operações`)).toBeTruthy()
    expect(pedidos[0].get('page')).toBe('0')
    expect(pedidos[0].get('size')).toBe('20')
    expect(pedidos[0].has('beneficiarioId')).toBe(false)
    expect(pedidos[0].getAll('status')).toEqual([])
  })

  it('cada linha tem um link real para o detalhe', async () => {
    listagem()
    server.use(http.get(url('/operacoes/:id'), () => new HttpResponse(null, { status: 404 })))
    const { router, user } = renderizarRota('/auditoria')

    await waitFor(() => expect(linhas().length).toBeGreaterThan(0))
    const link = within(linhas()[0]).getByRole('link', { name: /Abrir operação/ })
    await user.click(link)

    expect(router.state.location.pathname).toBe(`/operacoes/${pagina.content[0].id}`)
  })

  it('vazio e erro', async () => {
    listagem(() => HttpResponse.json({ ...pagina, content: [], totalElements: 0, totalPages: 0 }))
    const { unmount } = renderizarRota('/auditoria')
    expect(await screen.findByText('Nenhuma operação encontrada com estes filtros.')).toBeTruthy()
    unmount()

    listagem(() => HttpResponse.error())
    renderizarRota('/auditoria')
    expect((await screen.findByRole('alert')).textContent).toContain(MENSAGENS_ERRO.REDE_INDISPONIVEL)
  })
})

describe('Auditoria — filtros e paginação na URL (D63)', () => {
  it('status múltiplos vão para a URL e repetidos na query, voltando à primeira página', async () => {
    const pedidos = listagem()
    const { router, user } = renderizarRota('/auditoria?page=3')
    await waitFor(() => expect(pedidos).toHaveLength(1))
    expect(pedidos[0].get('page')).toBe('3')

    await user.click(screen.getByRole('checkbox', { name: 'Pendente na Central' }))
    await user.click(screen.getByRole('checkbox', { name: 'Rejeitada' }))

    await waitFor(() => expect(pedidos.at(-1)?.getAll('status')).toEqual(['PENDENTE', 'REJEITADA']))
    expect(pedidos.at(-1)?.get('page')).toBe('0')
    const busca = new URLSearchParams(router.state.location.search)
    expect(busca.getAll('status')).toEqual(['PENDENTE', 'REJEITADA'])
    expect(busca.has('page')).toBe(false)
  })

  it('o filtro de beneficiário vale ao enviar e vai para a URL', async () => {
    const pedidos = listagem()
    const { router, user } = renderizarRota('/auditoria')
    await waitFor(() => expect(pedidos).toHaveLength(1))

    await user.type(screen.getByLabelText('Beneficiário'), 'REJ123')
    expect(pedidos).toHaveLength(1) // digitar não consulta
    await user.click(screen.getByRole('button', { name: 'Filtrar' }))

    await waitFor(() => expect(pedidos.at(-1)?.get('beneficiarioId')).toBe('REJ123'))
    expect(new URLSearchParams(router.state.location.search).get('beneficiarioId')).toBe('REJ123')
  })

  it('Próxima pede page=1 e grava na URL; Anterior desabilitado na primeira página', async () => {
    const pedidos = listagem()
    const { router, user } = renderizarRota('/auditoria')
    await waitFor(() => expect(linhas().length).toBeGreaterThan(0))
    expect(screen.getByRole('button', { name: 'Anterior' }).hasAttribute('disabled')).toBe(true)

    await user.click(screen.getByRole('button', { name: 'Próxima' }))

    await waitFor(() => expect(pedidos.at(-1)?.get('page')).toBe('1'))
    expect(new URLSearchParams(router.state.location.search).get('page')).toBe('1')
  })

  it('polling de 5 s', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const pedidos = listagem()
    renderizarRota('/auditoria')
    await waitFor(() => expect(pedidos).toHaveLength(1))

    await vi.advanceTimersByTimeAsync(5000)

    await waitFor(() => expect(pedidos).toHaveLength(2))
  })
})
