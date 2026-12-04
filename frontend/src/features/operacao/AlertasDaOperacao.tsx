import { AlertCircle, AlertTriangle, Loader2 } from 'lucide-react'
import type { AcaoOperacao, OperacaoResponse } from '@/api/types'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { mensagemErroIntegracao, mensagemMotivoRejeicao } from '@/lib/errorMessages'
import { emInstabilidade, ultimoErroDeEnvio } from '@/lib/eventos'

const ROTULO_ACAO: Record<AcaoOperacao, string> = {
  REENVIAR: 'Reenviar',
  RECONSULTAR: 'Consultar novamente',
}

/** Alertas da tela 4 (spec 07). Os botões saem de `acoesDisponiveis`, nunca do status. */
export function AlertasDaOperacao({
  operacao,
  onAcao,
  acaoEmAndamento,
}: {
  operacao: OperacaoResponse
  onAcao: (acao: AcaoOperacao) => void
  acaoEmAndamento: boolean
}) {
  const acoes = operacao.acoesDisponiveis.map((a) => (
    <Button key={a} type="button" size="sm" disabled={acaoEmAndamento} onClick={() => onAcao(a)}>
      {acaoEmAndamento && <Loader2 className="animate-spin" aria-hidden="true" />}
      {ROTULO_ACAO[a]}
    </Button>
  ))

  if (operacao.status === 'REJEITADA') {
    return (
      <Alert variant="destructive">
        <AlertCircle aria-hidden="true" />
        <AlertTitle>Portabilidade rejeitada pela Central</AlertTitle>
        <AlertDescription>
          <p>{mensagemMotivoRejeicao(operacao.motivoRejeicao ?? 'DESCONHECIDO')}</p>
          <p>As parcelas foram liberadas e podem ser incluídas em nova operação.</p>
        </AlertDescription>
      </Alert>
    )
  }

  if (operacao.status === 'FALHA_ENVIO') {
    const erro = ultimoErroDeEnvio(operacao.eventos)
    return (
      <Alert className="border-orange-300 bg-orange-50 text-orange-950 dark:bg-orange-950/30 dark:text-orange-100">
        <AlertTriangle aria-hidden="true" />
        <AlertTitle>Não foi possível enviar à Central</AlertTitle>
        <AlertDescription>
          <p>{erro ? mensagemErroIntegracao(erro) : 'As tentativas automáticas de envio se esgotaram.'}</p>
          <p>As parcelas continuam reservadas para esta operação. Você pode reenviar com a mesma solicitação.</p>
          {acoes.length > 0 && <div className="mt-2 flex gap-2">{acoes}</div>}
        </AlertDescription>
      </Alert>
    )
  }

  if (operacao.status === 'EXPIRADA') {
    return (
      <Alert className="border-orange-300 bg-orange-50 text-orange-950 dark:bg-orange-950/30 dark:text-orange-100">
        <AlertTriangle aria-hidden="true" />
        <AlertTitle>A Central não deu uma resposta final no prazo</AlertTitle>
        <AlertDescription>
          <p>A solicitação foi aceita pela Central, mas as consultas automáticas esgotaram o prazo.</p>
          {acoes.length > 0 && <div className="mt-2 flex gap-2">{acoes}</div>}
        </AlertDescription>
      </Alert>
    )
  }

  if (emInstabilidade(operacao)) {
    return (
      <p role="status" className="flex items-center gap-2 text-sm text-amber-700 dark:text-amber-300">
        <AlertTriangle className="size-4" aria-hidden="true" />
        Instabilidade na Central — tentando novamente automaticamente
      </p>
    )
  }

  return null
}
