import type { StatusExibicao, StatusOperacao, StatusParcela } from '@/api/types'

export type CorStatus = 'amarelo' | 'verde' | 'vermelho' | 'laranja' | 'cinza'

/** Rótulos dos 7 status internos (painel de auditoria e trilha). */
export const STATUS_OPERACAO: Record<StatusOperacao, { rotulo: string }> = {
  SOLICITADA: { rotulo: 'Solicitada' },
  PENDENTE: { rotulo: 'Pendente na Central' },
  CONFIRMADA: { rotulo: 'Confirmada' },
  CONCLUIDA: { rotulo: 'Concluída' },
  REJEITADA: { rotulo: 'Rejeitada' },
  FALHA_ENVIO: { rotulo: 'Falha no envio' },
  EXPIRADA: { rotulo: 'Expirada' },
}

/** Status de exibição (CA-04.2) com as cores da spec 07. */
export const STATUS_EXIBICAO: Record<StatusExibicao, { rotulo: string; cor: CorStatus }> = {
  PENDENTE: { rotulo: 'Pendente', cor: 'amarelo' },
  CONFIRMADA: { rotulo: 'Confirmada', cor: 'verde' },
  REJEITADA: { rotulo: 'Rejeitada', cor: 'vermelho' },
  FALHA: { rotulo: 'Falha', cor: 'laranja' },
}

export const STATUS_PARCELA: Record<StatusParcela, { rotulo: string; cor: CorStatus }> = {
  ABERTA: { rotulo: 'Aberta', cor: 'verde' },
  EM_PORTABILIDADE: { rotulo: 'Em portabilidade', cor: 'amarelo' },
  PORTADA: { rotulo: 'Portada', cor: 'cinza' },
  LIQUIDADA: { rotulo: 'Liquidada', cor: 'cinza' },
}
