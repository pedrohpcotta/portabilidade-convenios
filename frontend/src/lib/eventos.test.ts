import { describe, expect, it } from 'vitest'
import type { EventoResponse } from '@/api/types'
import concluida from '@/test/fixtures/operacao-concluida.json'
import falhaEnvio from '@/test/fixtures/operacao-falha-envio.json'
import instavel from '@/test/fixtures/operacao-instavel.json'
import pendente from '@/test/fixtures/operacao-pendente.json'
import rejConsulta from '@/test/fixtures/operacao-rejeitada-consulta.json'
import rejEnvio from '@/test/fixtures/operacao-rejeitada-envio.json'
import timeout from '@/test/fixtures/operacao-timeout-concluida.json'
import { emInstabilidade, faseDaRejeicao, ultimoErroDeEnvio } from './eventos'

const ev = (o: { eventos: unknown[] }) => o.eventos as EventoResponse[]

describe('eventos da trilha', () => {
  it('faseDaRejeicao lê a fase do OPERACAO_REJEITADA real', () => {
    expect(faseDaRejeicao(ev(rejEnvio))).toBe('ENVIO')
    expect(faseDaRejeicao(ev(rejConsulta))).toBe('CONSULTA')
    expect(faseDaRejeicao(ev(concluida))).toBeNull()
  })

  it('ultimoErroDeEnvio prefere o ultimoErro do ENVIO_FALHOU_DEFINITIVO', () => {
    expect(ultimoErroDeEnvio(ev(falhaEnvio))).toEqual({
      tipo: 'CENTRAL_INDISPONIVEL',
      mensagem: 'Central indisponível (503)',
      httpStatus: 503,
    })
  })

  it('sem o definitivo, usa o erro da última tentativa; sem falha nenhuma, null', () => {
    expect(ultimoErroDeEnvio(ev(instavel))?.tipo).toBe('CENTRAL_INDISPONIVEL')
    expect(ultimoErroDeEnvio(ev(timeout))?.tipo).toBe('CENTRAL_TIMEOUT')
    expect(ultimoErroDeEnvio(ev(concluida))).toBeNull()
  })

  it('detalhe fora do formato esperado não quebra (o detalhe é um mapa livre)', () => {
    const torto = [{ ...falhaEnvio.eventos[6], detalhe: { ultimoErro: 'texto' } }] as unknown as EventoResponse[]
    expect(ultimoErroDeEnvio(torto)).toBeNull()
  })

  it('D67: instável só quando não terminal e o último evento é uma tentativa que falhou', () => {
    expect(emInstabilidade(instavel as never)).toBe(true)
    // LENTO tem consultas que voltaram "pendente", sem falha: não é instabilidade
    expect(pendente.tentativasConsulta).toBeGreaterThan(0)
    expect(emInstabilidade(pendente as never)).toBe(false)
    expect(emInstabilidade(falhaEnvio as never)).toBe(false) // terminal
  })
})
