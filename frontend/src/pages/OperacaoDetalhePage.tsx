import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { type ReactNode, useEffect } from 'react'
import { useParams, useSearchParams } from 'react-router'
import { toast } from 'sonner'
import { ApiError } from '@/api/client'
import { detalharOperacao, reconsultarOperacao, reenviarOperacao } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'
import type { AcaoOperacao, OperacaoResponse } from '@/api/types'
import { BadgeStatus } from '@/components/BadgeStatus'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card'
import { Skeleton } from '@/components/ui/skeleton'
import { AlertasDaOperacao } from '@/features/operacao/AlertasDaOperacao'
import { EventTimeline } from '@/features/operacao/EventTimeline'
import { OperacaoStepper } from '@/features/operacao/OperacaoStepper'
import { useContagemRegressiva } from '@/features/operacao/useContagemRegressiva'
import { formatarData, formatarDataHora, formatarMoeda } from '@/lib/format'
import { STATUS_EXIBICAO, STATUS_OPERACAO } from '@/lib/statusMapping'

export const INTERVALO_POLLING_MS = 2000

const ehErroDoCliente = (e: unknown) => e instanceof ApiError && e.status >= 400 && e.status < 500

/** Tela 4 (RF-04..RF-07): acompanhamento com polling até `terminal`, alertas e ações. */
export function OperacaoDetalhePage() {
  const { id = '' } = useParams()
  const queryClient = useQueryClient()

  const consulta = useQuery({
    queryKey: qk.operacao(id),
    queryFn: () => detalharOperacao(id),
    refetchInterval: (q) => (ehErroDoCliente(q.state.error) || q.state.data?.terminal ? false : INTERVALO_POLLING_MS),
  })

  // D69: o "Beneficiário atual" do header vem da URL; sem ele, grava o da própria operação (sem sobrescrever outro).
  const [busca, setBusca] = useSearchParams()
  const beneficiarioDaOperacao = consulta.data?.beneficiarioId
  useEffect(() => {
    if (beneficiarioDaOperacao && !busca.get('beneficiarioId')) {
      setBusca({ beneficiarioId: beneficiarioDaOperacao }, { replace: true })
    }
  }, [beneficiarioDaOperacao, busca, setBusca])

  // D62: o 202 atualiza na hora; o refetch traz a trilha com o evento novo; `terminal` false religa o polling.
  const acao = useMutation({
    mutationFn: (a: AcaoOperacao) => (a === 'REENVIAR' ? reenviarOperacao(id) : reconsultarOperacao(id)),
    onSuccess: async (op, a) => {
      toast.success(a === 'REENVIAR' ? 'Reenvio solicitado.' : 'Nova consulta solicitada.')
      queryClient.setQueryData(qk.operacao(id), op)
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: qk.operacao(id) }),
        queryClient.invalidateQueries({ queryKey: qk.operacoes() }),
      ])
    },
  })

  if (consulta.isPending) {
    return (
      <section className="space-y-4" aria-busy="true">
        <Skeleton className="h-8 w-64" />
        <Skeleton className="h-24 w-full" />
        <Skeleton className="h-48 w-full" />
      </section>
    )
  }

  if (consulta.isError) {
    return (
      <section className="space-y-4">
        <h2 className="text-xl font-semibold">Operação</h2>
        <ErrorAlert
          erro={consulta.error}
          titulo="Não foi possível carregar a operação"
          acao={
            <Button type="button" size="sm" variant="outline" onClick={() => consulta.refetch()}>
              Tentar novamente
            </Button>
          }
        />
      </section>
    )
  }

  const op = consulta.data
  const exibicao = STATUS_EXIBICAO[op.statusExibicao]
  return (
    <section className="space-y-6">
      <header className="flex flex-wrap items-center gap-3">
        <h2 className="text-xl font-semibold">Operação de portabilidade</h2>
        <BadgeStatus rotulo={exibicao.rotulo} cor={exibicao.cor} />
        <span className="text-sm text-muted-foreground">{STATUS_OPERACAO[op.status].rotulo}</span>
      </header>

      <OperacaoStepper operacao={op} />
      <AlertasDaOperacao operacao={op} onAcao={(a) => acao.mutate(a)} acaoEmAndamento={acao.isPending} />

      <div className="grid gap-4 md:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Dados da operação</CardTitle>
          </CardHeader>
          <CardContent>
            <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 text-sm">
              <Item rotulo="Operação">
                <span className="break-all">{op.id}</span>
              </Item>
              <Item rotulo="Beneficiário">{op.beneficiarioId}</Item>
              <Item rotulo="Credor cessionário">{op.credorCessionario}</Item>
              <Item rotulo="Protocolo">{op.protocolo ? <span className="break-all">{op.protocolo}</span> : '—'}</Item>
              <Item rotulo="Conta">
                {op.contaRecebimento.banco} · ag. {op.contaRecebimento.agencia} · conta{' '}
                <span>{op.contaRecebimento.contaMascarada}</span>
              </Item>
              <Item rotulo="Criada em">{formatarDataHora(op.criadaEm)}</Item>
              <Item rotulo="Atualizada em">{formatarDataHora(op.atualizadaEm)}</Item>
            </dl>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Processamento</CardTitle>
          </CardHeader>
          <CardContent className="space-y-1 text-sm">
            <p>Tentativas de envio: {op.tentativasEnvio}</p>
            <p>Consultas à Central: {op.tentativasConsulta}</p>
            {!op.terminal && <ProximaTentativa operacao={op} />}
            {op.terminal && <p className="text-muted-foreground">Processamento encerrado.</p>}
          </CardContent>
        </Card>
      </div>

      <Card>
        <CardHeader>
          <CardTitle>
            Parcelas · {op.parcelas.length} · Total {formatarMoeda(op.valorTotal)}
          </CardTitle>
        </CardHeader>
        <CardContent>
          <ul className="divide-y text-sm">
            {op.parcelas.map((p) => (
              <li key={p.parcelaId} className="flex justify-between gap-4 py-2">
                <span>
                  <span className="block">{p.parcelaId}</span>
                  <span className="text-xs text-muted-foreground">
                    {p.convenioId} · desconto em {formatarData(p.dataDesconto)}
                  </span>
                </span>
                <span className="tabular-nums">{formatarMoeda(p.valor)}</span>
              </li>
            ))}
          </ul>
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Trilha de auditoria</CardTitle>
        </CardHeader>
        <CardContent>
          <EventTimeline eventos={op.eventos} />
        </CardContent>
      </Card>
    </section>
  )
}

function Item({ rotulo, children }: { rotulo: string; children: ReactNode }) {
  return (
    <>
      <dt className="text-muted-foreground">{rotulo}</dt>
      <dd>{children}</dd>
    </>
  )
}

/** D61: "Nova consulta à Central em X s" (PENDENTE) ou "Novo envio…" (SOLICITADA). */
function ProximaTentativa({ operacao }: { operacao: OperacaoResponse }) {
  const segundos = useContagemRegressiva(operacao.proximaTentativaEm)
  if (segundos === null) return null
  const acao = operacao.status === 'SOLICITADA' ? 'Novo envio à Central' : 'Nova consulta à Central'
  return <p aria-live="polite">{segundos >= 1 ? `${acao} em ${segundos} s` : `${acao} a qualquer momento`}</p>
}
