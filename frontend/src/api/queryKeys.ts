/** Query keys centralizadas: toda leitura e invalidação passa por aqui. As de operação entram na Fase 7. */
export const qk = {
  convenios: () => ['convenios'] as const,
  autorizacoes: (beneficiarioId: string) => ['autorizacoes', beneficiarioId] as const,
  agenda: (beneficiarioId: string) => ['agenda', beneficiarioId] as const,
}
