import { useQuery } from '@tanstack/react-query'
import { obterConfiguracao } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'

/** Credor cessionário e versão do termo, do backend (D68). Não muda durante a sessão: lida uma vez. */
export function useConfiguracao() {
  return useQuery({ queryKey: qk.configuracao(), queryFn: obterConfiguracao, staleTime: Infinity })
}
