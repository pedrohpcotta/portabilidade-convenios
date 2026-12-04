import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it } from 'vitest'
import openapi from '../../../openapi.json'
import type { EventoResponse, TipoEvento } from '@/api/types'
import { ORIGENS, TIPOS_EVENTO } from '@/lib/eventos'
import falhaEnvio from '@/test/fixtures/operacao-falha-envio.json'
import rejEnvio from '@/test/fixtures/operacao-rejeitada-envio.json'
import timeout from '@/test/fixtures/operacao-timeout-concluida.json'
import { EventTimeline } from './EventTimeline'

const eventos = (o: { eventos: unknown[] }) => o.eventos as EventoResponse[]
const tiposDoSchema = openapi.components.schemas.EventoResponse.properties.tipo.enum as TipoEvento[]
const horaSP = (iso: string) =>
  new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Sao_Paulo', timeStyle: 'medium' }).format(new Date(iso))

describe('tradução dos eventos', () => {
  it('todo TipoEvento do openapi.json tem tradução, e não há tradução sobrando', () => {
    expect(tiposDoSchema.length).toBeGreaterThan(0)
    for (const tipo of tiposDoSchema) expect(TIPOS_EVENTO[tipo], tipo).toMatch(/\S/)
    expect(Object.keys(TIPOS_EVENTO).sort()).toEqual([...tiposDoSchema].sort())
  })

  it('toda origem do schema tem rótulo', () => {
    const origens = openapi.components.schemas.EventoResponse.properties.origem.enum
    expect(Object.keys(ORIGENS).sort()).toEqual([...origens].sort())
  })
})

describe('EventTimeline (trilha real do TIMEOUT)', () => {
  const lista = () => screen.getByRole('list', { name: 'Trilha de auditoria' })
  const itens = () => within(lista()).getAllByRole('listitem')

  it('lista os eventos em ordem, com o tipo traduzido, a transição e o horário em São Paulo', () => {
    render(<EventTimeline eventos={[...eventos(timeout)].reverse()} />)

    expect(itens().map((li) => li.querySelector('[data-tipo]')?.textContent)).toEqual(
      timeout.eventos.map((e) => TIPOS_EVENTO[e.tipo as TipoEvento]),
    )
    expect(itens()[0].textContent).toContain('→ Solicitada')
    expect(itens()[1].textContent).toContain('Sem mudança de status')
    expect(itens()[2].textContent).toContain('Solicitada → Pendente na Central')
    expect(itens()[2].textContent).toContain(horaSP(timeout.eventos[2].ocorridoEm))
  })

  it('o resumo mostra o replay da Central (replay=true) com o protocolo', () => {
    render(<EventTimeline eventos={eventos(timeout)} />)

    const aceito = itens()[2]
    expect(aceito.textContent).toContain('replay=true')
    expect(aceito.textContent).toContain(timeout.eventos[2].detalhe.protocolo as string)
    expect(itens()[1].textContent).toMatch(/Tentativa 1 · .*tempo/)
  })

  it('resumos de rejeição no envio e de falha definitiva', () => {
    const { unmount } = render(<EventTimeline eventos={eventos(rejEnvio)} />)
    expect(itens()[1].textContent).toMatch(/envio/i)
    unmount()

    render(<EventTimeline eventos={eventos(falhaEnvio)} />)
    expect(itens().at(-1)?.textContent).toMatch(/Tentativas esgotadas/)
  })

  it('"Ver retorno" é alcançável pelo Tab e abre o JSON formatado', async () => {
    const user = userEvent.setup()
    render(<EventTimeline eventos={eventos(timeout)} />)
    const aceito = itens()[2]
    const detalhes = aceito.querySelector('details') as HTMLDetailsElement
    const resumo = within(aceito).getByText('Ver retorno')
    expect(detalhes.open).toBe(false)

    // <summary> nativo: entra na ordem do Tab. O jsdom não simula Enter/Espaço nele (o navegador sim, conferido no
    // Chrome); aqui a ativação é pelo clique, que é o que o teclado dispara no navegador.
    for (let i = 0; i < 3 && document.activeElement !== resumo; i++) await user.tab()
    expect(document.activeElement).toBe(resumo)
    await user.click(resumo)

    expect(detalhes.open).toBe(true)
    expect(aceito.querySelector('pre')?.textContent).toBe(JSON.stringify(timeout.eventos[2].detalhe, null, 2))
  })

  it('o ícone de origem tem rótulo acessível', () => {
    render(<EventTimeline eventos={eventos(timeout)} />)

    expect(within(itens()[0]).getByRole('img', { name: `Origem: ${ORIGENS.USUARIO}` })).toBeTruthy()
    expect(within(itens()[2]).getByRole('img', { name: `Origem: ${ORIGENS.CENTRAL}` })).toBeTruthy()
  })
})
