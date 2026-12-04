import { screen, waitFor, within } from '@testing-library/react'
import { http, HttpResponse } from 'msw'
import { describe, expect, it } from 'vitest'
import { MENSAGENS_ERRO } from '@/lib/errorMessages'
import autorizacaoExistente from '@/test/fixtures/autorizacao-existente.json'
import autorizacoes from '@/test/fixtures/autorizacoes.json'
import autorizacoesVazia from '@/test/fixtures/autorizacoes-vazia.json'
import convenios from '@/test/fixtures/convenios.json'
import problem503 from '@/test/fixtures/problem-503-central-indisponivel.json'
import { problema, url } from '@/test/handlers'
import { renderizarRota } from '@/test/render'
import { server } from '@/test/server'

const BEN = autorizacoes[0].beneficiarioId
const NOME_CONV_001 = convenios.find((c) => c.convenioId === autorizacoes[0].convenioId)!.nome

/** GET /autorizacoes começa vazio e passa a ter a autorização depois de um POST aceito; conta os POSTs. */
function optinComEstado() {
  const estado = { posts: [] as unknown[], registrada: false }
  server.use(
    http.get(url('/autorizacoes'), () => HttpResponse.json(estado.registrada ? autorizacoes : autorizacoesVazia)),
    http.post(url('/autorizacoes'), async ({ request }) => {
      estado.posts.push(await request.json())
      estado.registrada = true
      return HttpResponse.json(autorizacoes[0], { status: 201 })
    }),
  )
  return estado
}

async function abrirDialog(user: ReturnType<typeof renderizarRota>['user']) {
  await user.click(await screen.findByRole('button', { name: 'Registrar autorização' }))
  return screen.findByRole('dialog', { name: 'Registrar autorização' })
}

describe('Tela Beneficiário / Opt-in', () => {
  it('sem beneficiário, pede o ID e mostra a dica dos prefixos de simulação', async () => {
    renderizarRota('/')

    expect(await screen.findByLabelText('ID do beneficiário')).toBeTruthy()
    expect(screen.queryByRole('heading', { name: 'Autorizações' })).toBeNull()
    expect(screen.getByText(/REJ, INDISP, TIMEOUT, LENTO, RECUSA, INVALIDA/)).toBeTruthy()
  })

  it('buscar grava ?beneficiarioId= na URL e lista as autorizações com o nome do convênio', async () => {
    const { router, user } = renderizarRota('/')

    await user.type(await screen.findByLabelText('ID do beneficiário'), `${BEN}{Enter}`)

    expect(new URLSearchParams(router.state.location.search).get('beneficiarioId')).toBe(BEN)
    const lista = await screen.findByRole('list', { name: 'Autorizações registradas' })
    expect(within(lista).getByText(NOME_CONV_001)).toBeTruthy()
    expect(within(lista).getByText(/Termo v1/)).toBeTruthy()
  })

  it('com autorização, oferece "Ver agenda" para a agenda do beneficiário', async () => {
    renderizarRota(`/?beneficiarioId=${BEN}`)

    const link = await screen.findByRole('link', { name: 'Ver agenda' })
    expect(link.getAttribute('href')).toBe(`/beneficiarios/${BEN}/agenda`)
  })

  it('sem autorização, mostra o estado vazio e não oferece a agenda', async () => {
    server.use(http.get(url('/autorizacoes'), () => HttpResponse.json(autorizacoesVazia)))
    renderizarRota(`/?beneficiarioId=${BEN}`)

    expect(await screen.findByText(/Nenhuma autorização registrada/)).toBeTruthy()
    expect(screen.queryByRole('link', { name: 'Ver agenda' })).toBeNull()
  })

  it('erro ao listar mostra o ErrorAlert com "Tentar novamente"', async () => {
    server.use(http.get(url('/autorizacoes'), () => problema(problem503)))
    renderizarRota(`/?beneficiarioId=${BEN}`)

    const alerta = await screen.findByRole('alert')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.CENTRAL_INDISPONIVEL)
    expect(within(alerta).getByRole('button', { name: 'Tentar novamente' })).toBeTruthy()
  })
})

describe('Dialog de consentimento', () => {
  it('mostra a versão do termo vinda de GET /configuracao (D68)', async () => {
    optinComEstado()
    server.use(
      http.get(url('/configuracao'), () =>
        HttpResponse.json({ credorCessionario: 'NOVA-CREDORA-SA', termoVersao: 'v9' }),
      ),
    )
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const dialog = await abrirDialog(user)

    expect(await within(dialog).findByText(/versão v9/)).toBeTruthy()
  })

  it('submit sem aceite mostra o erro e não chama a API', async () => {
    const estado = optinComEstado()
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const dialog = await abrirDialog(user)

    await user.selectOptions(within(dialog).getByLabelText('Convênio'), 'CONV-001')
    await user.click(within(dialog).getByRole('button', { name: 'Autorizar' }))

    expect(await within(dialog).findByText('É preciso aceitar o termo para continuar.')).toBeTruthy()
    expect(within(dialog).getByRole('checkbox', { name: /Autorizo a consulta/ }).getAttribute('aria-invalid')).toBe(
      'true',
    )
    expect(estado.posts).toEqual([])
  })

  it('submit sem convênio mostra o erro do campo', async () => {
    const estado = optinComEstado()
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const dialog = await abrirDialog(user)

    await user.click(within(dialog).getByRole('checkbox', { name: /Autorizo a consulta/ }))
    await user.click(within(dialog).getByRole('button', { name: 'Autorizar' }))

    expect(await within(dialog).findByText('Selecione o convênio.')).toBeTruthy()
    expect(estado.posts).toEqual([])
  })

  it('com aceite: POST com o corpo esperado, fecha o Dialog, atualiza a lista e mostra o toast', async () => {
    const estado = optinComEstado()
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    expect(await screen.findByText(/Nenhuma autorização registrada/)).toBeTruthy()
    const dialog = await abrirDialog(user)

    await user.selectOptions(within(dialog).getByLabelText('Convênio'), 'CONV-001')
    await user.click(within(dialog).getByRole('checkbox', { name: /Autorizo a consulta/ }))
    await user.click(within(dialog).getByRole('button', { name: 'Autorizar' }))

    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(estado.posts).toEqual([{ beneficiarioId: BEN, convenioId: 'CONV-001', aceiteTermo: true }])
    expect(await screen.findByText('Autorização registrada.')).toBeTruthy()
    expect(await screen.findByRole('link', { name: 'Ver agenda' })).toBeTruthy()
  })

  it('autorização que já existia (200) avisa no toast', async () => {
    server.use(http.post(url('/autorizacoes'), () => HttpResponse.json(autorizacaoExistente, { status: 200 })))
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const dialog = await abrirDialog(user)

    await user.selectOptions(within(dialog).getByLabelText('Convênio'), 'CONV-001')
    await user.click(within(dialog).getByRole('checkbox', { name: /Autorizo a consulta/ }))
    await user.click(within(dialog).getByRole('button', { name: 'Autorizar' }))

    expect(await screen.findByText('Esta autorização já estava registrada.')).toBeTruthy()
  })

  it('503 no POST mostra o ErrorAlert com o código para suporte dentro do Dialog, que continua aberto', async () => {
    server.use(http.post(url('/autorizacoes'), () => problema(problem503)))
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const dialog = await abrirDialog(user)

    await user.selectOptions(within(dialog).getByLabelText('Convênio'), 'CONV-001')
    await user.click(within(dialog).getByRole('checkbox', { name: /Autorizo a consulta/ }))
    await user.click(within(dialog).getByRole('button', { name: 'Autorizar' }))

    const alerta = await within(dialog).findByRole('alert')
    expect(alerta.textContent).toContain(MENSAGENS_ERRO.CENTRAL_INDISPONIVEL)
    expect(alerta.textContent).toContain(`Código para suporte: ${problem503.correlationId}`)
    expect(screen.getByRole('dialog')).toBeTruthy()
  })

  it('a11y: foco entra no Dialog ao abrir e volta ao botão ao fechar com Esc', async () => {
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const gatilho = await screen.findByRole('button', { name: 'Registrar autorização' })

    await user.click(gatilho)
    const dialog = await screen.findByRole('dialog', { name: 'Registrar autorização' })

    await waitFor(() => expect(dialog.contains(document.activeElement)).toBe(true))
    expect(within(dialog).getByLabelText('Convênio')).toBeTruthy()
    expect(within(dialog).getByLabelText(/Autorizo a consulta/)).toBeTruthy()

    await user.keyboard('{Escape}')
    await waitFor(() => expect(screen.queryByRole('dialog')).toBeNull())
    expect(document.activeElement).toBe(gatilho)
  })

  it('a11y: o checkbox do aceite é marcado pelo teclado (Tab + Espaço)', async () => {
    const { user } = renderizarRota(`/?beneficiarioId=${BEN}`)
    const dialog = await abrirDialog(user)
    const aceite = within(dialog).getByRole('checkbox', { name: /Autorizo a consulta/ })

    while (document.activeElement !== aceite) await user.tab()
    await user.keyboard(' ')

    expect(aceite.getAttribute('aria-checked')).toBe('true')
  })
})
