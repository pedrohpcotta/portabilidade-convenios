import { useMutation } from '@tanstack/react-query'
import { Loader2 } from 'lucide-react'
import { Link, Navigate, useLocation, useNavigate, useParams } from 'react-router'
import { toast } from 'sonner'
import { ApiError } from '@/api/client'
import { criarOperacao } from '@/api/endpoints'
import { MAX_RETRIES } from '@/api/queryClient'
import type { OperacaoRequest, ParcelaAgenda } from '@/api/types'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { useConfiguracao } from '@/features/configuracao/useConfiguracao'
import { ContaRecebimentoForm } from '@/features/operacao/ContaRecebimentoForm'
import type { ContaRecebimento } from '@/features/operacao/contaRecebimento'
import { impressaoDaOperacao, useChaveIdempotencia } from '@/features/operacao/useChaveIdempotencia'
import { formatarData, formatarMoeda, somarValores } from '@/lib/format'

/** O que a agenda passa para a tela de nova operação, pelo state da rota (spec 07, tela 3). */
export interface EstadoNovaOperacao {
  parcelas: ParcelaAgenda[]
}

/** D58: só rede (status 0) e 5xx se repetem, até 2 vezes, sempre com a mesma chave (variável da mutation). */
const repetirCriacao = (falhas: number, erro: unknown) =>
  falhas < MAX_RETRIES && erro instanceof ApiError && (erro.status === 0 || erro.status >= 500)

/** Tela 3 (RF-03, RF-04): conta de recebimento e confirmação com Idempotency-Key estável (D57). */
export function NovaOperacaoPage() {
  const { beneficiarioId = '' } = useParams()
  const estado = useLocation().state as EstadoNovaOperacao | null
  const navigate = useNavigate()
  const configuracao = useConfiguracao()
  const chaveDe = useChaveIdempotencia()
  const agenda = `/beneficiarios/${encodeURIComponent(beneficiarioId)}/agenda`

  const criar = useMutation({
    mutationFn: ({ req, chave }: { req: OperacaoRequest; chave: string }) => criarOperacao(req, chave),
    retry: repetirCriacao,
    meta: { erroTratadoLocalmente: true },
    onSuccess: (resposta) => {
      if (resposta.headers.get('Idempotent-Replayed') === 'true') {
        toast.info('Solicitação já registrada', {
          description: 'Mostrando a operação criada antes.',
        })
      }
      navigate(`/operacoes/${encodeURIComponent(resposta.dados.id)}`)
    },
  })

  if (!estado?.parcelas?.length) return <Navigate to={agenda} replace />
  const parcelas = estado.parcelas
  const total = somarValores(parcelas.map((p) => p.valor))

  function confirmar(conta: ContaRecebimento) {
    if (criar.isPending) return
    const ids = parcelas.map((p) => p.parcelaId)
    criar.mutate({
      req: { beneficiarioId, parcelas: ids, contaRecebimento: conta },
      chave: chaveDe(impressaoDaOperacao(ids, conta)),
    })
  }

  const erro = criar.error
  const errosDeCampo = erro instanceof ApiError && erro.code === 'VALIDACAO' ? erro.errors : SEM_ERROS

  return (
    <section className="max-w-3xl space-y-6">
      <h2 className="text-xl font-semibold">Nova operação</h2>

      <div className="space-y-2">
        <ul className="divide-y rounded-md border text-sm">
          {parcelas.map((p) => (
            <li key={p.parcelaId} className="flex justify-between gap-4 px-3 py-2">
              <span>
                {p.convenioNome} · {formatarData(p.dataDesconto)}
                <span className="block text-xs text-muted-foreground">{p.parcelaId}</span>
              </span>
              <span className="tabular-nums">{formatarMoeda(p.valor)}</span>
            </li>
          ))}
        </ul>
        <p className="font-medium">
          {parcelas.length} parcela(s) · Total {formatarMoeda(total)}
        </p>
        {/* D68: só informativo; se a configuração falhar, o envio segue (o backend usa o próprio valor). */}
        {configuracao.isPending ? (
          <Skeleton className="h-5 w-64" aria-label="Carregando o credor cessionário" />
        ) : configuracao.data ? (
          <p className="text-sm text-muted-foreground">
            Credor cessionário:{' '}
            <span className="font-medium text-foreground">{configuracao.data.credorCessionario}</span>
          </p>
        ) : null}
      </div>

      <ContaRecebimentoForm
        onConfirmar={confirmar}
        errosDoServidor={errosDeCampo}
        rodape={
          <>
            {erro && (
              <ErrorAlert
                erro={erro}
                titulo="Portabilidade não solicitada"
                acao={
                  <Button asChild size="sm" variant="outline">
                    <Link to={agenda}>Voltar para a agenda</Link>
                  </Button>
                }
              />
            )}
            <div className="flex gap-2">
              <Button type="submit" disabled={criar.isPending}>
                {criar.isPending && <Loader2 className="animate-spin" aria-hidden="true" />}
                {criar.isPending ? (
                  <>
                    Enviando…
                    <span className="sr-only"> Confirmar portabilidade</span>
                  </>
                ) : (
                  'Confirmar portabilidade'
                )}
              </Button>
              {!erro && (
                <Button asChild variant="outline">
                  <Link to={agenda}>Voltar para a agenda</Link>
                </Button>
              )}
            </div>
          </>
        }
      />
    </section>
  )
}

const SEM_ERROS: never[] = []
