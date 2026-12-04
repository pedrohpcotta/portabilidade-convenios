import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { MENSAGENS_ERRO, mensagemErroIntegracao, mensagemMotivoRejeicao } from '@/lib/errorMessages'
import { TIPOS_EVENTO } from '@/lib/eventos'
import { formatarMoeda } from '@/lib/format'
import concluida from '@/test/fixtures/operacao-concluida.json'
import expirada from '@/test/fixtures/operacao-expirada.json'
import falhaEnvio from '@/test/fixtures/operacao-falha-envio.json'
import instavel from '@/test/fixtures/operacao-instavel.json'
import pendente from '@/test/fixtures/operacao-pendente.json'
import reconsulta from '@/test/fixtures/operacao-reconsulta.json'
import reenvio from '@/test/fixtures/operacao-reenvio.json'
import rejConsulta from '@/test/fixtures/operacao-rejeitada-consulta.json'
import problem404 from '@/test/fixtures/problem-404-operacao-nao-encontrada.json'
import problem409 from '@/test/fixtures/problem-409-acao-nao-permitida.json'
import { problema, url } from '@/test/handlers'
import { renderizarRota } from '@/test/render'
import { server } from '@/test/server'

const normal = (s: string | null | undefined) => (s ?? '').replace(/\u00a0/g, ' ')

/**
 * GET /operacoes/:id devolve os corpos na ordem (o último se repete); depois de um POST de ação, devolve `depoisDaAcao`.
 * `log` guarda a ordem das chamadas.
 */
function backend(opcoes: {
  get: unknown[]
  acao?: {
    caminho: 'reenvio' | 'reconsulta'
    resposta: () => Response
    depoisDaAcao?: unknown
  }
}) {
  const log: string[] = []
  let gets = 0
  let agiu = false
  server.use(
    http.get(url('/operacoes/:id'), () => {
      log.push('GET')
      const corpo =
        agiu && opcoes.acao?.depoisDaAcao ? opcoes.acao.depoisDaAcao : opcoes.get[Math.min(gets, opcoes.get.length - 1)]
      gets++
      return HttpResponse.json(corpo as object)
    }),
  )
  if (opcoes.acao) {
    const { caminho, resposta } = opcoes.acao
    server.use(
      http.post(url(`/operacoes/:id/${caminho}`), () => {
        log.push(`POST ${caminho}`)
        const r = resposta()
        if (r.status === 202) agiu = true
        return r
      }),
    )
  }
  return { log, gets: () => log.filter((l) => l === 'GET').length }
}

const abrir = (op: { id: string }) => renderizarRota(`/operacoes/${op.id}`)
const badge = () => document.querySelector('[data-slot="badge"]')?.textContent

beforeEach(() => vi.useFakeTimers({ shouldAdvanceTime: true }))
afterEach(() => vi.useRealTimers())

describe('Detalhe — dados', () => {
  it('mostra status, protocolo, conta mascarada, valor, parcelas e tentativas', async () => {
    backend({ get: [concluida] })
    abrir(concluida)

    expect(await screen.findByText(concluida.protocolo)).toBeTruthy()
    expect(badge()).toBe('Confirmada')
    expect(screen.getByText('Conta', { selector: 'dt' }).nextElementSibling?.textContent).toBe(
      '341 · ag. 1234 · conta *****-0',
    )
    expect(normal(document.body.textContent)).toContain(normal(formatarMoeda(concluida.valorTotal)))
    expect(screen.getByText(concluida.parcelas[0].parcelaId)).toBeTruthy()
    expect(screen.getByText(/Consultas à Central/).textContent).toContain(String(concluida.tentativasConsulta))
  })

  it('preenche o "Beneficiário atual" do header com o beneficiário da operação (D69)', async () => {
    backend({ get: [concluida] })
    const { router } = abrir(concluida)

    await waitFor(() =>
      expect((screen.getByLabelText('Beneficiário atual') as HTMLInputElement).value).toBe(concluida.beneficiarioId),
    )
    expect(router.state.location.pathname).toBe(`/operacoes/${concluida.id}`)
    expect(new URLSearchParams(router.state.location.search).get('beneficiarioId')).toBe(concluida.beneficiarioId)
    expect(screen.getByRole('link', { name: 'Carteira' }).getAttribute('href')).toBe(
      `/carteira?beneficiarioId=${concluida.beneficiarioId}`,
    )
  })

  it('não sobrescreve um beneficiário que já está na URL', async () => {
    backend({ get: [concluida] })
    renderizarRota(`/operacoes/${concluida.id}?beneficiarioId=OUTRO`)

    expect(await screen.findByText(concluida.protocolo)).toBeTruthy()
    await vi.advanceTimersByTimeAsync(100)
    expect((screen.getByLabelText('Beneficiário atual') as HTMLInputElement).value).toBe('OUTRO')
  })

  it('404 mostra o ErrorAlert e não repete a requisição', async () => {
    let gets = 0
    server.use(
      http.get(url('/operacoes/:id'), () => {
        gets++
        return problema(problem404)
      }),
    )
    renderizarRota('/operacoes/inexistente')

    expect((await screen.findByRole('alert')).textContent).toContain(MENSAGENS_ERRO.OPERACAO_NAO_ENCONTRADA)
    await vi.advanceTimersByTimeAsync(5000)
    expect(gets).toBe(1)
  })
})

describe('Detalhe — F-04 polling', () => {
  it('PENDENTE, PENDENTE e CONCLUIDA → exatamente 3 GETs, e nenhum depois do terminal', async () => {
    const { gets } = backend({ get: [pendente, pendente, concluida] })
    abrir(pendente)

    await screen.findByText(pendente.protocolo)
    expect(gets()).toBe(1)
    await vi.advanceTimersByTimeAsync(2000)
    await waitFor(() => expect(gets()).toBe(2))
    await vi.advanceTimersByTimeAsync(2000)
    await waitFor(() => expect(badge()).toBe('Confirmada'))
    expect(gets()).toBe(3)

    await vi.advanceTimersByTimeAsync(10_000)
    expect(gets()).toBe(3)
  })
})

describe('Detalhe — stepper (D60)', () => {
  it('marca o passo atual com aria-current e escreve o estado em texto', async () => {
    backend({ get: [pendente] })
    abrir(pendente)

    const lista = await screen.findByRole('list', {
      name: 'Andamento da operação',
    })
    const atual = within(lista)
      .getAllByRole('listitem')
      .find((li) => li.getAttribute('aria-current') === 'step')
    expect(atual?.textContent).toContain('Confirmada pela Central')
    expect(atual?.textContent).toContain('Em andamento')
    expect(within(lista).getAllByText('Concluído')).toHaveLength(2)
  })

  it('rejeição na consulta deixa o passo "Confirmada pela Central" como falha', async () => {
    backend({ get: [rejConsulta] })
    abrir(rejConsulta)

    const lista = await screen.findByRole('list', {
      name: 'Andamento da operação',
    })
    const atual = within(lista)
      .getAllByRole('listitem')
      .find((li) => li.getAttribute('aria-current') === 'step')
    expect(atual?.textContent).toContain('Confirmada pela Central')
    expect(atual?.textContent).toContain('Falhou')
    expect(atual?.textContent).toContain('Rejeitada pela Central na consulta')
  })
})

describe('Detalhe — F-05 alertas e ações', () => {
  it('REJEITADA mostra o motivo traduzido e que as parcelas foram liberadas, sem ações', async () => {
    backend({ get: [rejConsulta] })
    abrir(rejConsulta)

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(mensagemMotivoRejeicao(rejConsulta.motivoRejeicao as string))
    expect(alerta.textContent).toContain('As parcelas foram liberadas e podem ser incluídas em nova operação.')
    expect(screen.queryByRole('button', { name: 'Reenviar' })).toBeNull()
  })

  it('FALHA_ENVIO mostra o último erro traduzido; Reenviar chama o endpoint, atualiza na hora e recomeça o polling', async () => {
    const { log, gets } = backend({
      get: [falhaEnvio],
      acao: {
        caminho: 'reenvio',
        resposta: () => HttpResponse.json(reenvio, { status: 202 }),
        depoisDaAcao: reenvio,
      },
    })
    const { user } = abrir(falhaEnvio)

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(mensagemErroIntegracao({ tipo: 'CENTRAL_INDISPONIVEL' }))
    await vi.advanceTimersByTimeAsync(4000)
    expect(gets()).toBe(1) // terminal: sem polling

    await user.click(within(alerta).getByRole('button', { name: 'Reenviar' }))

    await waitFor(() => expect(badge()).toBe('Pendente'))
    expect(screen.queryByRole('button', { name: 'Reenviar' })).toBeNull()
    await waitFor(() => expect(log.indexOf('GET', log.indexOf('POST reenvio'))).toBeGreaterThan(-1)) // trilha refeita
    expect(await screen.findByText(TIPOS_EVENTO.REENVIO_SOLICITADO)).toBeTruthy()
    const antes = gets()
    await vi.advanceTimersByTimeAsync(2000)
    await waitFor(() => expect(gets()).toBeGreaterThan(antes)) // polling voltou
    expect(log.filter((l) => l === 'POST reenvio')).toHaveLength(1)
  })

  it('EXPIRADA mostra "Consultar novamente", que chama a reconsulta', async () => {
    const { log } = backend({
      get: [expirada],
      acao: {
        caminho: 'reconsulta',
        resposta: () => HttpResponse.json(reconsulta, { status: 202 }),
        depoisDaAcao: reconsulta,
      },
    })
    const { user } = abrir(expirada)

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toMatch(/prazo/i)
    await user.click(within(alerta).getByRole('button', { name: 'Consultar novamente' }))

    await waitFor(() => expect(badge()).toBe('Pendente'))
    expect(log).toContain('POST reconsulta')
  })

  it('409 na ação vira toast com a mensagem mapeada', async () => {
    backend({
      get: [falhaEnvio],
      acao: { caminho: 'reenvio', resposta: () => problema(problem409) },
    })
    const { user } = abrir(falhaEnvio)

    await user.click(await screen.findByRole('button', { name: 'Reenviar' }))

    expect(await screen.findByText(MENSAGENS_ERRO.ACAO_NAO_PERMITIDA)).toBeTruthy()
  })
})

describe('Detalhe — contagem regressiva e instabilidade (D61, D67)', () => {
  it('PENDENTE: "Nova consulta à Central em 7 s", depois 4 s, depois "a qualquer momento"', async () => {
    const op = {
      ...pendente,
      proximaTentativaEm: new Date(Date.now() + 7000).toISOString(),
    }
    backend({ get: [op] })
    abrir(op)

    expect(await screen.findByText('Nova consulta à Central em 7 s')).toBeTruthy()
    await vi.advanceTimersByTimeAsync(3000)
    expect(await screen.findByText('Nova consulta à Central em 4 s')).toBeTruthy()
    await vi.advanceTimersByTimeAsync(5000)
    expect(await screen.findByText('Nova consulta à Central a qualquer momento')).toBeTruthy()
  })

  it('SOLICITADA instável: "Novo envio à Central em…" e o aviso de instabilidade', async () => {
    const op = {
      ...instavel,
      proximaTentativaEm: new Date(Date.now() + 5000).toISOString(),
    }
    backend({ get: [op] })
    abrir(op)

    expect(await screen.findByText('Novo envio à Central em 5 s')).toBeTruthy()
    expect(screen.getByText('Instabilidade na Central — tentando novamente automaticamente')).toBeTruthy()
  })

  it('PENDENTE sem falha não mostra instabilidade; terminal não mostra contagem', async () => {
    backend({ get: [pendente] })
    const { unmount } = abrir(pendente)
    await screen.findByText(pendente.protocolo)
    expect(screen.queryByText(/Instabilidade/)).toBeNull()
    unmount()

    backend({ get: [concluida] })
    abrir(concluida)
    await screen.findByText(concluida.protocolo)
    expect(screen.queryByText(/Nova consulta à Central/)).toBeNull()
  })
})
