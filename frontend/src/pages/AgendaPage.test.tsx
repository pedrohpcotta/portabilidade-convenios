import { act, screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { MENSAGENS_ERRO, MENSAGENS_INELEGIBILIDADE } from '@/lib/errorMessages'
import { formatarMoeda, somarValores } from '@/lib/format'
import agenda from '@/test/fixtures/agenda.json'
import problem403 from '@/test/fixtures/problem-403-autorizacao-ausente.json'
import problem503 from '@/test/fixtures/problem-503-central-indisponivel.json'
import { problema, url } from '@/test/handlers'
import { renderizarRota } from '@/test/render'
import { server } from '@/test/server'
import type { EstadoNovaOperacao } from './NovaOperacaoPage'

const BEN = agenda.beneficiarioId
const ROTA = `/beneficiarios/${BEN}/agenda`
const elegiveis = agenda.parcelas.filter((p) => p.elegivel)
const inelegiveis = agenda.parcelas.filter((p) => !p.elegivel)

/** Nome acessível do checkbox de uma parcela, terminando no valor formatado (escapado: "R$" tem "$"). */
const porValor = (valor: number) =>
  new RegExp(`no valor de ${formatarMoeda(valor).replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}$`)

/** Texto sem o espaço não separável do Intl, para comparar com strings digitadas. */
const normal = (s: string | null | undefined) => (s ?? '').replace(/\u00a0/g, ' ')

async function linhas() {
  const tabela = await screen.findByRole('table', { name: /Agenda de descontos/ })
  return within(tabela).getAllByRole('row').slice(1) // sem o cabeçalho
}

function checkboxDa(linha: HTMLElement) {
  return within(linha).getByRole('checkbox')
}

function rodape() {
  return screen.getByRole('status', { name: 'Resumo da seleção' })
}

describe('Agenda — F-01 seleção, elegibilidade e total', () => {
  it('lista todas as parcelas da agenda com os dados da linha', async () => {
    renderizarRota(ROTA)

    const rows = await linhas()
    expect(rows).toHaveLength(agenda.parcelas.length)
    const primeira = agenda.parcelas[0]
    expect(normal(rows[0].textContent)).toContain(normal(formatarMoeda(primeira.valor)))
    expect(rows[0].textContent).toContain(primeira.credorAtual)
    expect(rows[0].textContent).toContain(primeira.convenioNome)
  })

  it('inelegíveis têm o checkbox desabilitado; elegíveis, habilitado', async () => {
    renderizarRota(ROTA)

    const rows = await linhas()
    agenda.parcelas.forEach((p, i) => {
      expect(checkboxDa(rows[i]).hasAttribute('disabled')).toBe(!p.elegivel)
    })
    expect(inelegiveis.length).toBeGreaterThan(0)
  })

  it('o motivo da inelegibilidade aparece traduzido no tooltip ao focar o ícone de ajuda', async () => {
    renderizarRota(ROTA)
    const rows = await linhas()
    const i = agenda.parcelas.findIndex((p) => p.motivoInelegibilidade === 'EM_OPERACAO_LOCAL')

    const ajuda = within(rows[i]).getByRole('button', { name: 'Por que esta parcela não é elegível?' })
    act(() => ajuda.focus())

    const tooltip = await screen.findByRole('tooltip')
    expect(tooltip.textContent).toContain(MENSAGENS_INELEGIBILIDADE.EM_OPERACAO_LOCAL)
  })

  it('o total soma só as selecionadas e acompanha marcar/desmarcar', async () => {
    const { user } = renderizarRota(ROTA)
    await linhas()
    const [a, b] = elegiveis
    const caixa = (p: (typeof elegiveis)[number]) =>
      screen.getByRole('checkbox', { name: porValor(p.valor) })

    await user.click(caixa(a))
    await user.click(caixa(b))

    expect(normal(rodape().textContent)).toContain(
      `2 parcelas selecionadas · Total ${normal(formatarMoeda(somarValores([a.valor, b.valor])))}`,
    )

    await user.click(caixa(a))
    expect(normal(rodape().textContent)).toContain(`1 parcela selecionada · Total ${normal(formatarMoeda(b.valor))}`)
  })

  it('"Portar selecionadas" fica desabilitado sem seleção', async () => {
    renderizarRota(ROTA)
    await linhas()

    expect(normal(rodape().textContent)).toContain('0 parcelas selecionadas · Total R$ 0,00')
    expect(screen.getByRole('button', { name: 'Portar selecionadas' }).hasAttribute('disabled')).toBe(true)
  })

  it('"selecionar todas" marca só as elegíveis', async () => {
    const { user } = renderizarRota(ROTA)
    await linhas()

    await user.click(screen.getByRole('checkbox', { name: 'Selecionar todas as parcelas elegíveis' }))

    const total = normal(formatarMoeda(somarValores(elegiveis.map((p) => p.valor))))
    expect(normal(rodape().textContent)).toContain(`${elegiveis.length} parcelas selecionadas · Total ${total}`)
  })

  it('teclado: Tab chega ao checkbox de uma elegível e Espaço marca', async () => {
    const { user } = renderizarRota(ROTA)
    await linhas()
    const alvo = screen.getByRole('checkbox', {
      name: porValor(elegiveis[0].valor),
    })

    for (let i = 0; i < 40 && document.activeElement !== alvo; i++) await user.tab()
    expect(document.activeElement).toBe(alvo)
    await user.keyboard(' ')

    expect(alvo.getAttribute('aria-checked')).toBe('true')
    expect(normal(rodape().textContent)).toContain('1 parcela selecionada')
  })

  it('"Portar selecionadas" leva à nova operação com as parcelas no state da rota', async () => {
    const { router, user } = renderizarRota(ROTA)
    await linhas()
    const [a, b] = elegiveis

    await user.click(screen.getByRole('checkbox', { name: porValor(a.valor) }))
    await user.click(screen.getByRole('checkbox', { name: porValor(b.valor) }))
    await user.click(screen.getByRole('button', { name: 'Portar selecionadas' }))

    expect(router.state.location.pathname).toBe(`/beneficiarios/${BEN}/operacoes/nova`)
    const estado = router.state.location.state as EstadoNovaOperacao
    expect(estado.parcelas.map((p) => p.parcelaId)).toEqual([a.parcelaId, b.parcelaId])
  })
})

describe('Agenda — estados de carregamento e erro', () => {
  it('mostra skeleton enquanto carrega', async () => {
    let liberar: () => void = () => {}
    server.use(
      http.get(url('/beneficiarios/:id/agenda'), async () => {
        await new Promise<void>((r) => (liberar = r))
        return HttpResponse.json(agenda)
      }),
    )
    renderizarRota(ROTA)

    expect(await screen.findByLabelText('Carregando agenda')).toBeTruthy()
    liberar()
    await linhas()
    expect(screen.queryByLabelText('Carregando agenda')).toBeNull()
  })

  it('F-06: 503 mostra a mensagem amigável e "Tentar novamente", que refaz a consulta', async () => {
    let chamadas = 0
    server.use(
      http.get(url('/beneficiarios/:id/agenda'), () =>
        ++chamadas <= 3 ? problema(problem503) : HttpResponse.json(agenda),
      ),
    )
    const { user } = renderizarRota(ROTA)

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.CENTRAL_INDISPONIVEL)
    expect(chamadas).toBe(3) // 1 + 2 retries automáticos (QueryClient)

    await user.click(within(alerta).getByRole('button', { name: 'Tentar novamente' }))

    expect(await linhas()).toHaveLength(agenda.parcelas.length)
    expect(chamadas).toBe(4)
    expect(screen.queryByRole('alert')).toBeNull()
  })

  it('403 sem autorização oferece "Registrar autorização" na tela do beneficiário', async () => {
    server.use(http.get(url('/beneficiarios/:id/agenda'), () => problema(problem403)))
    renderizarRota(ROTA)

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.AUTORIZACAO_AUSENTE)
    const cta = within(alerta).getByRole('link', { name: 'Registrar autorização' })
    expect(cta.getAttribute('href')).toBe(`/?beneficiarioId=${BEN}`)
    expect(within(alerta).queryByRole('button', { name: 'Tentar novamente' })).toBeNull()
  })

  it('agenda vazia mostra mensagem', async () => {
    server.use(http.get(url('/beneficiarios/:id/agenda'), () => HttpResponse.json({ ...agenda, parcelas: [] })))
    renderizarRota(ROTA)

    expect(await screen.findByText('Nenhuma parcela na agenda deste beneficiário.')).toBeTruthy()
  })
})

describe('Nova operação (placeholder até a Fase 7)', () => {
  it('sem state da rota volta para a agenda', async () => {
    const { router } = renderizarRota(`/beneficiarios/${BEN}/operacoes/nova`)

    await waitFor(() => expect(router.state.location.pathname).toBe(ROTA))
  })
})
