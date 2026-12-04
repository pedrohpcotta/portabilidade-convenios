import { MutationCache, QueryClient } from '@tanstack/react-query'
import { toast } from 'sonner'
import { mensagemAmigavel } from '@/lib/errorMessages'
import { ApiError } from './client'

declare module '@tanstack/react-query' {
  interface Register {
    mutationMeta: {
      /** A tela mostra o erro (ErrorAlert); o toast global não repete. */
      erroTratadoLocalmente?: boolean
    }
  }
}

export const MAX_RETRIES = 2

/** Spec 07 §Tratamento global: 4xx nunca se repete; 5xx, rede (status 0) e erro desconhecido até 2 vezes. */
export function deveRepetir(falhas: number, erro: unknown): boolean {
  if (erro instanceof ApiError && erro.status >= 400 && erro.status < 500) return false
  return falhas < MAX_RETRIES
}

/** Backoff curto (0,5 s, 1 s, … até 4 s); os testes passam 0. */
const atrasoPadrao = (tentativa: number) => Math.min(500 * 2 ** tentativa, 4000)

export function criarQueryClient(opcoes: { retryDelay?: number } = {}): QueryClient {
  return new QueryClient({
    mutationCache: new MutationCache({
      onError: (erro, _variaveis, _contexto, mutation) => {
        if (mutation.meta?.erroTratadoLocalmente) return
        toast.error(mensagemAmigavel(erro), {
          description: erro instanceof ApiError ? `Código para suporte: ${erro.correlationId}` : undefined,
        })
      },
    }),
    defaultOptions: {
      queries: {
        retry: deveRepetir,
        retryDelay: opcoes.retryDelay ?? atrasoPadrao,
        refetchOnWindowFocus: false,
      },
      // Cada mutation decide o próprio retry (a de operação, na Fase 7, repete com a mesma Idempotency-Key).
      mutations: { retry: false, retryDelay: opcoes.retryDelay ?? atrasoPadrao },
    },
  })
}
