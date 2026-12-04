/** Query keys centralizadas: toda leitura e invalidação passa por aqui. */
export const qk = {
  convenios: () => ['convenios'] as const,
  autorizacoes: (beneficiarioId: string) => ['autorizacoes', beneficiarioId] as const,
  agenda: (beneficiarioId: string) => ['agenda', beneficiarioId] as const,
  operacao: (operacaoId: string) => ['operacao', operacaoId] as const,
  /** Prefixo de todas as listas da auditoria (invalidação). */
  operacoes: () => ['operacoes'] as const,
}
