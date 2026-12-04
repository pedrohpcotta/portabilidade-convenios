import { describe, expect, it } from 'vitest'
import openapi from '../../openapi.json'
import { ApiError } from '@/api/client'
import {
  MENSAGENS_ERRO,
  MENSAGENS_INELEGIBILIDADE,
  MENSAGENS_MOTIVO_REJEICAO,
  mensagemAmigavel,
  mensagemErroIntegracao,
  mensagemInelegibilidade,
  mensagemMotivoRejeicao,
} from './errorMessages'

const schemas = openapi.components.schemas

/** Toda chave do enum do schema precisa de mensagem não vazia: um código novo no backend quebra este teste. */
function semMensagem(valores: readonly (string | null)[], mapa: Record<string, string>) {
  return valores.filter((v): v is string => v !== null).filter((v) => !mapa[v]?.trim())
}

describe('errorMessages × OpenAPI', () => {
  it('tem mensagem para todo ErrorCode do ProblemDetail', () => {
    const codes = schemas.ProblemDetail.properties.code.enum
    expect(codes.length).toBeGreaterThan(10)
    expect(semMensagem(codes, MENSAGENS_ERRO)).toEqual([])
  })

  it('tem mensagem para todo motivo de rejeição', () => {
    expect(semMensagem(schemas.MotivoRejeicao.enum, MENSAGENS_MOTIVO_REJEICAO)).toEqual([])
  })

  it('tem mensagem para todo motivo de inelegibilidade', () => {
    const motivos = schemas.ParcelaAgenda.properties.motivoInelegibilidade.enum
    expect(semMensagem(motivos, MENSAGENS_INELEGIBILIDADE)).toEqual([])
  })

  it('tem mensagem para o erro de rede, que só existe no cliente', () => {
    expect(MENSAGENS_ERRO.REDE_INDISPONIVEL).toMatch(/conex/i)
  })
})

describe('mensagemAmigavel', () => {
  const erro = (code: string | undefined, detail?: string) =>
    new ApiError({
      status: 503,
      code,
      title: 't',
      detail,
      correlationId: 'c',
      errors: [],
    })

  it('usa a mensagem mapeada do code', () => {
    expect(mensagemAmigavel(erro('CENTRAL_INDISPONIVEL', 'detalhe do backend'))).toBe(
      MENSAGENS_ERRO.CENTRAL_INDISPONIVEL,
    )
  })

  it('sem code conhecido, cai no detail do ProblemDetail', () => {
    expect(mensagemAmigavel(erro(undefined, 'detalhe do backend'))).toBe('detalhe do backend')
    expect(mensagemAmigavel(erro('CODIGO_NOVO', 'outro detalhe'))).toBe('outro detalhe')
  })

  it('sem code nem detail, ou erro que não é da API, usa a mensagem genérica', () => {
    expect(mensagemAmigavel(erro(undefined))).toMatch(/inesperado/i)
    expect(mensagemAmigavel(new Error('x'))).toMatch(/inesperado/i)
  })
})

describe('motivos', () => {
  it('traduz o motivo de rejeição e mostra o código cru quando é desconhecido', () => {
    expect(mensagemMotivoRejeicao('MARGEM_CONSIGNAVEL_INSUFICIENTE')).toBe(
      MENSAGENS_MOTIVO_REJEICAO.MARGEM_CONSIGNAVEL_INSUFICIENTE,
    )
    expect(mensagemMotivoRejeicao('MOTIVO_NOVO')).toContain('MOTIVO_NOVO')
  })

  it('traduz o motivo de inelegibilidade', () => {
    expect(mensagemInelegibilidade('EM_OPERACAO_LOCAL')).toBe(MENSAGENS_INELEGIBILIDADE.EM_OPERACAO_LOCAL)
  })
})

describe('mensagens de erro de integração (D59)', () => {
  it.each(['CENTRAL_INDISPONIVEL', 'CENTRAL_TIMEOUT', 'CENTRAL_RESPOSTA_INVALIDA', 'CENTRAL_ERRO_CLIENTE'])(
    '%s tem mensagem própria',
    (tipo) => {
      const m = mensagemErroIntegracao({ tipo, mensagem: 'bruta' })
      expect(m).not.toBe('')
      expect(m).not.toBe('bruta')
    },
  )

  it('CENTRAL_REJEICAO:<codigo> usa o motivo de rejeição traduzido', () => {
    expect(
      mensagemErroIntegracao({
        tipo: 'CENTRAL_REJEICAO:PARCELA_INDISPONIVEL',
        mensagem: 'x',
      }),
    ).toBe(mensagemMotivoRejeicao('PARCELA_INDISPONIVEL'))
  })

  it('tipo desconhecido cai na mensagem gravada', () => {
    expect(mensagemErroIntegracao({ tipo: 'OUTRO', mensagem: 'Algo aconteceu' })).toBe('Algo aconteceu')
  })
})
