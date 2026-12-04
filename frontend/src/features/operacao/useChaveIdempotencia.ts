import { useCallback, useRef } from "react";

/**
 * D57: Idempotency-Key estável por intenção. Mesma impressão (seleção + conta) → mesma chave; impressão diferente →
 * chave nova. A chave nasce no primeiro pedido. Retries e duplo clique reusam a mesma (RNF-02).
 */
export function useChaveIdempotencia(): (impressao: string) => string {
  const atual = useRef<{ impressao: string; chave: string } | null>(null);
  return useCallback((impressao: string) => {
    if (atual.current?.impressao !== impressao)
      atual.current = { impressao, chave: crypto.randomUUID() };
    return atual.current.chave;
  }, []);
}

/** Impressão da intenção: parcelas ordenadas (a ordem não muda a operação) + dados da conta. */
export function impressaoDaOperacao(
  parcelas: readonly string[],
  conta: { banco: string; agencia: string; conta: string },
) {
  return JSON.stringify([
    [...parcelas].sort(),
    conta.banco,
    conta.agencia,
    conta.conta,
  ]);
}
