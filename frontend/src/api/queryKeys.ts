import type { FiltroOperacoes } from './endpoints'

/** Query keys centralizadas: toda leitura e invalidação passa por aqui. */
export const qk = {
  configuracao: () => ['configuracao'] as const,
  convenios: () => ['convenios'] as const,
  autorizacoes: (beneficiarioId: string) => ['autorizacoes', beneficiarioId] as const,
  agenda: (beneficiarioId: string) => ['agenda', beneficiarioId] as const,
  operacao: (operacaoId: string) => ['operacao', operacaoId] as const,
  /** Sem filtro: prefixo de todas as listas da auditoria (invalidação). */
  operacoes: (filtro?: FiltroOperacoes) => (filtro ? (['operacoes', filtro] as const) : (['operacoes'] as const)),
  carteira: (beneficiarioId: string) => ['carteira', beneficiarioId] as const,
}
