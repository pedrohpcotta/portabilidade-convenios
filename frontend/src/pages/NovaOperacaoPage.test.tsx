import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { MENSAGENS_ERRO } from '@/lib/errorMessages'
import { formatarMoeda, somarValores } from '@/lib/format'
import agenda from '@/test/fixtures/agenda.json'
import operacaoCriada from '@/test/fixtures/operacao-criada.json'
import operacaoReplay from '@/test/fixtures/operacao-replay.json'
import problem400 from '@/test/fixtures/problem-400-validacao.json'
import problem409 from '@/test/fixtures/problem-409-parcela-em-outra-operacao.json'
import problem422 from '@/test/fixtures/problem-422-idempotency-key-reutilizada.json'
import problem503 from '@/test/fixtures/problem-503-central-indisponivel.json'
import { problema, url } from '@/test/handlers'
import { renderizarRota } from '@/test/render'
import { server } from '@/test/server'
import type { EstadoNovaOperacao } from './NovaOperacaoPage'

const BEN = agenda.beneficiarioId
const elegiveis = agenda.parcelas.filter((p) => p.elegivel)
const normal = (s: string | null | undefined) => (s ?? '').replace(/\u00a0/g, ' ')

type Parcela = EstadoNovaOperacao['parcelas'][number]
const comSelecao = (parcelas: Parcela[]) => ({
  pathname: `/beneficiarios/${BEN}/operacoes/nova`,
  state: { parcelas } satisfies EstadoNovaOperacao,
})
const SELECAO = elegiveis.slice(0, 2) as Parcela[]

interface Pedido {
  chave: string | null
  corpo: unknown
}

/** POST /operacoes respondendo na sequência dada (a última se repete); guarda chave e corpo de cada pedido. */
function postsOperacao(...respostas: (() => Response | Promise<Response>)[]) {
  const pedidos: Pedido[] = []
  server.use(
    http.post(url('/operacoes'), async ({ request }) => {
      pedidos.push({
        chave: request.headers.get('Idempotency-Key'),
        corpo: await request.json(),
      })
      return respostas[Math.min(pedidos.length, respostas.length) - 1]()
    }),
    http.get(url('/operacoes/:id'), () => HttpResponse.json(operacaoCriada)),
  )
  return pedidos
}

const aceita = () => HttpResponse.json(operacaoCriada, { status: 202 })

async function preencherConta(user: ReturnType<typeof renderizarRota>['user'], conta = ['341', '1234', '56789-0']) {
  const [banco, agencia, numero] = conta
  for (const [rotulo, valor] of [
    ['Banco', banco],
    ['Agência', agencia],
    ['Conta', numero],
  ] as const) {
    const campo = await screen.findByLabelText(rotulo)
    await user.clear(campo)
    await user.type(campo, valor)
  }
}

const confirmar = () => screen.getByRole('button', { name: /Confirmar portabilidade/ })

describe('Nova operação — resumo', () => {
  it('mostra as parcelas, o total e o credor cessionário como informação', async () => {
    renderizarRota(comSelecao(SELECAO))

    expect(await screen.findByRole('heading', { name: 'Nova operação' })).toBeTruthy()
    const total = normal(formatarMoeda(somarValores(SELECAO.map((p) => p.valor))))
    expect(normal(screen.getByText(/parcela\(s\) · Total/).textContent)).toContain(`2 parcela(s) · Total ${total}`)
    // D68: o credor chega por GET /configuracao (assíncrono)
    expect((await screen.findByText(/Credor cessionário/)).textContent).toContain('NOVA-CREDORA-SA')
  })

  it('o credor cessionário vem de GET /configuracao (D68), não de configuração do front', async () => {
    server.use(
      http.get(url('/configuracao'), () =>
        HttpResponse.json({ credorCessionario: 'OUTRA-CREDORA', termoVersao: 'v1' }),
      ),
    )
    renderizarRota(comSelecao(SELECAO))

    expect(await screen.findByText('OUTRA-CREDORA')).toBeTruthy()
    expect(screen.getByText(/Credor cessionário/).textContent).not.toContain('NOVA-CREDORA-SA')
  })
})

describe('Nova operação — F-07 validação da conta', () => {
  it('banco, agência e conta inválidos mostram as mensagens nos campos e não chamam a API', async () => {
    const pedidos = postsOperacao(aceita)
    const { user } = renderizarRota(comSelecao(SELECAO))

    await preencherConta(user, ['34', '12a4', '56789'])
    await user.click(confirmar())

    expect(await screen.findByText('O banco tem 3 dígitos.')).toBeTruthy()
    expect(screen.getByText('A agência tem 4 dígitos.')).toBeTruthy()
    expect(screen.getByText('Use o formato 12345-6 (até 12 dígitos, hífen e o dígito).')).toBeTruthy()
    expect(screen.getByLabelText('Banco').getAttribute('aria-invalid')).toBe('true')
    expect(pedidos).toHaveLength(0)
  })

  it('400 VALIDACAO real do backend vai para os campos certos', async () => {
    postsOperacao(() => problema(problem400))
    const { user } = renderizarRota(comSelecao(SELECAO))

    await preencherConta(user)
    await user.click(confirmar())

    expect(await screen.findByText(problem400.errors[0].message)).toBeTruthy() // contaRecebimento.banco
    expect(screen.getByLabelText('Banco').getAttribute('aria-invalid')).toBe('true')
    expect(screen.getByText(problem400.errors[1].message)).toBeTruthy() // contaRecebimento.conta
    expect(screen.getByLabelText('Conta').getAttribute('aria-invalid')).toBe('true')
  })

  it('envia o corpo esperado e navega para o detalhe da operação', async () => {
    const pedidos = postsOperacao(aceita)
    const { router, user } = renderizarRota(comSelecao(SELECAO))

    await preencherConta(user)
    await user.click(confirmar())

    await waitFor(() => expect(router.state.location.pathname).toBe(`/operacoes/${operacaoCriada.id}`))
    expect(pedidos).toHaveLength(1)
    expect(pedidos[0].corpo).toEqual({
      beneficiarioId: BEN,
      parcelas: SELECAO.map((p) => p.parcelaId),
      contaRecebimento: { banco: '341', agencia: '1234', conta: '56789-0' },
    })
  })
})

describe('Nova operação — idempotência (D57, D58)', () => {
  it('F-02: duplo clique em Confirmar → um pedido, ou todos com a mesma chave; botão desabilitado com spinner', async () => {
    let liberar: () => void = () => {}
    const pedidos = postsOperacao(async () => {
      await new Promise<void>((r) => (liberar = r))
      return aceita()
    })
    const { user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.dblClick(confirmar())

    await waitFor(() => expect(confirmar().hasAttribute('disabled')).toBe(true))
    expect(confirmar().textContent).toMatch(/Enviando/)
    liberar()
    await waitFor(() => expect(pedidos.length).toBeGreaterThanOrEqual(1))
    expect(new Set(pedidos.map((p) => p.chave)).size).toBe(1)
  })

  it('F-03: 503 e depois 202 → o retry automático reusa a mesma Idempotency-Key', async () => {
    const pedidos = postsOperacao(() => problema(problem503), aceita)
    const { router, user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())

    await waitFor(() => expect(router.state.location.pathname).toBe(`/operacoes/${operacaoCriada.id}`))
    expect(pedidos).toHaveLength(2)
    expect(pedidos[0].chave).toMatch(/^[0-9a-f-]{36}$/)
    expect(pedidos[1].chave).toBe(pedidos[0].chave)
  })

  it('F-03: erro de rede também repete com a mesma chave', async () => {
    const pedidos = postsOperacao(() => HttpResponse.error(), aceita)
    const { router, user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())

    await waitFor(() => expect(router.state.location.pathname).toBe(`/operacoes/${operacaoCriada.id}`))
    expect(pedidos.map((p) => p.chave)).toEqual([pedidos[0].chave, pedidos[0].chave])
  })

  it('4xx não repete: 422 → um pedido e o ErrorAlert com link para a agenda', async () => {
    const pedidos = postsOperacao(() => problema(problem422))
    const { user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.IDEMPOTENCY_KEY_REUTILIZADA)
    expect(within(alerta).getByRole('link', { name: 'Voltar para a agenda' }).getAttribute('href')).toBe(
      `/beneficiarios/${BEN}/agenda`,
    )
    expect(pedidos).toHaveLength(1)
  })

  it('sem mudar nada, um novo envio depois de erro usa a MESMA chave', async () => {
    const pedidos = postsOperacao(() => problema(problem409), aceita)
    const { user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())
    await screen.findByRole('alert')
    await user.click(confirmar())

    await waitFor(() => expect(pedidos).toHaveLength(2))
    expect(pedidos[1].chave).toBe(pedidos[0].chave)
  })

  it('mudando a conta, o novo envio usa uma chave NOVA', async () => {
    const pedidos = postsOperacao(() => problema(problem409), aceita)
    const { user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())
    await screen.findByRole('alert')
    await preencherConta(user, ['341', '1234', '11111-1'])
    await user.click(confirmar())

    await waitFor(() => expect(pedidos).toHaveLength(2))
    expect(pedidos[1].chave).not.toBe(pedidos[0].chave)
  })

  it('outra seleção (outra visita à tela) usa outra chave', async () => {
    const pedidos = postsOperacao(aceita)
    const primeira = renderizarRota(comSelecao(SELECAO))
    await preencherConta(primeira.user)
    await primeira.user.click(confirmar())
    await waitFor(() => expect(pedidos).toHaveLength(1))
    primeira.unmount()

    const segunda = renderizarRota(comSelecao(elegiveis.slice(2, 3) as Parcela[]))
    await preencherConta(segunda.user)
    await segunda.user.click(confirmar())

    await waitFor(() => expect(pedidos).toHaveLength(2))
    expect(pedidos[1].chave).not.toBe(pedidos[0].chave)
  })

  it('409 PARCELA_EM_OUTRA_OPERACAO mostra a mensagem mapeada e o caminho de volta', async () => {
    postsOperacao(() => problema(problem409))
    const { user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.PARCELA_EM_OUTRA_OPERACAO)
    expect(within(alerta).getByRole('link', { name: 'Voltar para a agenda' })).toBeTruthy()
  })

  it('replay (200 + Idempotent-Replayed) mostra "Solicitação já registrada" e abre a operação', async () => {
    postsOperacao(() =>
      HttpResponse.json(operacaoReplay, {
        status: 200,
        headers: { 'Idempotent-Replayed': 'true' },
      }),
    )
    const { router, user } = renderizarRota(comSelecao(SELECAO))
    await preencherConta(user)

    await user.click(confirmar())

    expect(await screen.findByText('Solicitação já registrada')).toBeTruthy()
    await waitFor(() => expect(router.state.location.pathname).toBe(`/operacoes/${operacaoReplay.id}`))
  })
})
