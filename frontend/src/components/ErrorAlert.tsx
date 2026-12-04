import { AlertCircle } from 'lucide-react'
import type { ReactNode } from 'react'
import { ApiError } from '@/api/client'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { mensagemAmigavel } from '@/lib/errorMessages'

/** Erro de API para o usuário: mensagem amigável, código para suporte (correlationId) e uma ação opcional. */
export function ErrorAlert({
  erro,
  titulo = 'Não foi possível concluir',
  acao,
}: {
  erro: unknown
  titulo?: string
  acao?: ReactNode
}) {
  return (
    <Alert variant="destructive">
      <AlertCircle aria-hidden="true" />
      <AlertTitle>{titulo}</AlertTitle>
      <AlertDescription>
        <p>{mensagemAmigavel(erro)}</p>
        {erro instanceof ApiError && (
          <p className="text-xs opacity-80">Código para suporte: {erro.correlationId}</p>
        )}
        {acao && <div className="mt-2">{acao}</div>}
      </AlertDescription>
    </Alert>
  )
}
