import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { formatarData, formatarMoeda } from '@/lib/format'
import carteira from '@/test/fixtures/carteira.json'
import { url } from '@/test/handlers'
import { renderizarRota } from '@/test/render'
import { server } from '@/test/server'

const normal = (s: string | null | undefined) => (s ?? '').replace(/\u00a0/g, ' ')

function carteiraResponde(corpo: unknown = carteira) {
  const pedidos: URLSearchParams[] = []
  server.use(
    http.get(url('/carteira'), ({ request }) => {
      pedidos.push(new URL(request.url).searchParams)
      return HttpResponse.json(corpo as object)
    }),
  )
  return pedidos
}

describe('Carteira', () => {
  it('lista as parcelas portadas do beneficiário atual com a conta mascarada e o link da operação', async () => {
    const pedidos = carteiraResponde()
    renderizarRota('/carteira?beneficiarioId=LENTO1')

    const item = carteira[0]
    const linha = (await screen.findByText(item.parcelaId)).closest('tr') as HTMLElement
    const texto = normal(linha.textContent)
    expect(texto).toContain(item.convenioId)
    expect(texto).toContain(formatarData(item.dataDesconto))
    expect(texto).toContain(normal(formatarMoeda(item.valor)))
    expect(texto).toContain('*****-0')
    expect(
      within(linha)
        .getByRole('link', { name: /Ver operação/ })
        .getAttribute('href'),
    ).toBe(`/operacoes/${item.operacaoId}`)
    expect(pedidos[0].get('beneficiarioId')).toBe('LENTO1')
  })

  it('sem beneficiário atual, pede um e não consulta', async () => {
    const pedidos = carteiraResponde()
    renderizarRota('/carteira')

    expect(await screen.findByText(/Informe um beneficiário/)).toBeTruthy()
    expect(pedidos).toHaveLength(0)
  })

  it('carteira vazia', async () => {
    carteiraResponde([])
    renderizarRota('/carteira?beneficiarioId=X1')

    await waitFor(() => expect(screen.getByText('Nenhuma parcela portada para este beneficiário.')).toBeTruthy())
  })
})
