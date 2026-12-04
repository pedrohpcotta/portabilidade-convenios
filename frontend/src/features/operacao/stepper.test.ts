import { describe, expect, it } from 'vitest'
import type { OperacaoResponse } from '@/api/types'
import concluida from '@/test/fixtures/operacao-concluida.json'
import criada from '@/test/fixtures/operacao-criada.json'
import expirada from '@/test/fixtures/operacao-expirada.json'
import falhaEnvio from '@/test/fixtures/operacao-falha-envio.json'
import pendente from '@/test/fixtures/operacao-pendente.json'
import rejConsulta from '@/test/fixtures/operacao-rejeitada-consulta.json'
import rejEnvio from '@/test/fixtures/operacao-rejeitada-envio.json'
import { passosDoStepper, type EstadoPasso } from './stepper'

const op = (o: unknown) => o as OperacaoResponse
const estados = (o: unknown) => passosDoStepper(op(o)).map((p) => p.estado)

describe('passosDoStepper (D60)', () => {
  it('tem sempre os 4 passos na ordem da spec 07', () => {
    expect(passosDoStepper(op(criada)).map((p) => p.rotulo)).toEqual([
      'Solicitada',
      'Enviada à Central',
      'Confirmada pela Central',
      'Conta de recebimento atualizada',
    ])
  })

  it.each<[string, unknown, EstadoPasso[]]>([
    ['SOLICITADA', criada, ['concluido', 'atual', 'pendente', 'pendente']],
    ['PENDENTE', pendente, ['concluido', 'concluido', 'atual', 'pendente']],
    ['CONFIRMADA', { ...concluida, status: 'CONFIRMADA' }, ['concluido', 'concluido', 'concluido', 'atual']],
    ['CONCLUIDA', concluida, ['concluido', 'concluido', 'concluido', 'concluido']],
    ['REJEITADA no envio (RECUSA)', rejEnvio, ['concluido', 'erro', 'pendente', 'pendente']],
    ['REJEITADA na consulta (REJ)', rejConsulta, ['concluido', 'concluido', 'erro', 'pendente']],
    ['FALHA_ENVIO', falhaEnvio, ['concluido', 'alerta', 'pendente', 'pendente']],
    ['EXPIRADA', expirada, ['concluido', 'concluido', 'alerta', 'pendente']],
  ])('%s', (_nome, operacao, esperado) => {
    expect(estados(operacao)).toEqual(esperado)
  })

  it('o passo "Enviada à Central" mostra o protocolo quando existe', () => {
    expect(passosDoStepper(op(pendente))[1].descricao).toBe(`Protocolo ${pendente.protocolo}`)
    expect(passosDoStepper(op(criada))[1].descricao).toBeUndefined()
  })

  it('rejeição no envio e na consulta têm descrições diferentes', () => {
    expect(passosDoStepper(op(rejEnvio))[1].descricao).toBe('Recusada pela Central no envio')
    expect(passosDoStepper(op(rejConsulta))[2].descricao).toBe('Rejeitada pela Central na consulta')
  })

  it('REJEITADA sem fase na trilha cai no protocolo: com protocolo é consulta, sem é envio', () => {
    const semEvento = (o: typeof rejConsulta | typeof rejEnvio) => ({
      ...o,
      eventos: o.eventos.slice(0, 1),
    })
    expect(estados(semEvento(rejConsulta))[2]).toBe('erro')
    expect(estados(semEvento(rejEnvio))[1]).toBe('erro')
  })
})
