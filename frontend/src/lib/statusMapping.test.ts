import { describe, expect, it } from 'vitest'
import openapi from '../../openapi.json'
import { STATUS_EXIBICAO, STATUS_OPERACAO, STATUS_PARCELA } from './statusMapping'

const schemas = openapi.components.schemas

describe('statusMapping × OpenAPI', () => {
  it('cobre todos os status internos da operação', () => {
    expect(Object.keys(STATUS_OPERACAO).sort()).toEqual([...schemas.OperacaoResponse.properties.status.enum].sort())
  })

  it('cobre os 4 status de exibição, com as cores da spec 07', () => {
    expect(Object.keys(STATUS_EXIBICAO).sort()).toEqual(
      [...schemas.OperacaoResponse.properties.statusExibicao.enum].sort(),
    )
    expect(STATUS_EXIBICAO.PENDENTE.cor).toBe('amarelo')
    expect(STATUS_EXIBICAO.CONFIRMADA.cor).toBe('verde')
    expect(STATUS_EXIBICAO.REJEITADA.cor).toBe('vermelho')
    expect(STATUS_EXIBICAO.FALHA.cor).toBe('laranja')
  })

  it('cobre todos os status de parcela da agenda', () => {
    expect(Object.keys(STATUS_PARCELA).sort()).toEqual([...schemas.ParcelaAgenda.properties.status.enum].sort())
    for (const { rotulo } of Object.values(STATUS_PARCELA)) expect(rotulo.trim()).not.toBe('')
  })
})
