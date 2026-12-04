import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { listarOperacoes, type FiltroOperacoes } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'
import type { StatusOperacao } from '@/api/types'
import { BadgeStatus } from '@/components/BadgeStatus'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatarDataHora, formatarMoeda } from '@/lib/format'
import { STATUS_EXIBICAO, STATUS_OPERACAO } from '@/lib/statusMapping'

export const TAMANHO_PAGINA = 20
export const INTERVALO_AUDITORIA_MS = 5000
const TODOS_STATUS = Object.keys(STATUS_OPERACAO) as StatusOperacao[]

/** D63: filtros e página na URL; `beneficiarioId` é o mesmo parâmetro do "Beneficiário atual" do header. */
function useFiltroDaUrl() {
  const [busca, setBusca] = useSearchParams()
  const filtro: FiltroOperacoes = {
    beneficiarioId: busca.get('beneficiarioId') ?? '',
    status: TODOS_STATUS.filter((s) => busca.getAll('status').includes(s)),
    page: Math.max(0, Number.parseInt(busca.get('page') ?? '0', 10) || 0),
    size: TAMANHO_PAGINA,
  }

  /** Mudar filtro volta para a primeira página; mudar página mantém os filtros. */
  function aplicar(mudanca: Partial<Omit<FiltroOperacoes, 'size'>>) {
    const novo = { ...filtro, page: 0, ...mudanca }
    const params = new URLSearchParams()
    if (novo.beneficiarioId) params.set('beneficiarioId', novo.beneficiarioId)
    for (const s of novo.status) params.append('status', s)
    if (novo.page > 0) params.set('page', String(novo.page))
    setBusca(params)
  }

  return { filtro, aplicar }
}

/** Tela 5 (RF-08): todas as operações, com filtros, paginação e polling leve. */
export function AuditoriaPage() {
  const { filtro, aplicar } = useFiltroDaUrl()
  const navigate = useNavigate()
  const lista = useQuery({
    queryKey: qk.operacoes(filtro),
    queryFn: () => listarOperacoes(filtro),
    refetchInterval: INTERVALO_AUDITORIA_MS,
    placeholderData: keepPreviousData,
  })

  function alternarStatus(status: StatusOperacao, marcado: boolean) {
    aplicar({ status: marcado ? [...filtro.status, status] : filtro.status.filter((s) => s !== status) })
  }

  const dados = lista.data
  return (
    <section className="space-y-4">
      <h2 className="text-xl font-semibold">Painel de auditoria</h2>

      <div className="flex flex-wrap items-end gap-6 rounded-md border p-4">
        <FiltroBeneficiario
          key={filtro.beneficiarioId}
          inicial={filtro.beneficiarioId}
          onAplicar={(beneficiarioId) => aplicar({ beneficiarioId })}
        />
        <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Status</legend>
          <div className="flex flex-wrap gap-x-4 gap-y-2">
            {TODOS_STATUS.map((s) => (
              <div key={s} className="flex items-center gap-1.5">
                <Checkbox
                  id={`status-${s}`}
                  checked={filtro.status.includes(s)}
                  onCheckedChange={(v) => alternarStatus(s, v === true)}
                />
                <Label htmlFor={`status-${s}`} className="font-normal">
                  {STATUS_OPERACAO[s].rotulo}
                </Label>
              </div>
            ))}
          </div>
        </fieldset>
      </div>

      {lista.isError && !dados && (
        <ErrorAlert
          erro={lista.error}
          titulo="Não foi possível carregar as operações"
          acao={
            <Button type="button" size="sm" variant="outline" onClick={() => lista.refetch()}>
              Tentar novamente
            </Button>
          }
        />
      )}

      {lista.isPending && <Skeleton className="h-64 w-full" />}

      {dados && dados.content.length === 0 && (
        <p className="text-sm text-muted-foreground">Nenhuma operação encontrada com estes filtros.</p>
      )}

      {dados && dados.content.length > 0 && (
        <>
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Beneficiário</TableHead>
                <TableHead className="text-right">Parcelas</TableHead>
                <TableHead className="text-right">Valor total</TableHead>
                <TableHead>Status</TableHead>
                <TableHead>Protocolo</TableHead>
                <TableHead>Criada em</TableHead>
                <TableHead>Atualizada em</TableHead>
                <TableHead>
                  <span className="sr-only">Detalhe</span>
                </TableHead>
              </TableRow>
            </TableHeader>
            <TableBody>
              {dados.content.map((op) => {
                const exibicao = STATUS_EXIBICAO[op.statusExibicao]
                const detalhe = `/operacoes/${encodeURIComponent(op.id)}`
                return (
                  <TableRow
                    key={op.id}
                    className="cursor-pointer"
                    onClick={(e) => {
                      if (!(e.target as HTMLElement).closest('a')) navigate(detalhe)
                    }}
                  >
                    <TableCell className="font-medium">{op.beneficiarioId}</TableCell>
                    <TableCell className="text-right tabular-nums">{op.quantidadeParcelas}</TableCell>
                    <TableCell className="text-right tabular-nums">{formatarMoeda(op.valorTotal)}</TableCell>
                    <TableCell>
                      <div className="flex flex-col items-start gap-0.5">
                        <BadgeStatus rotulo={exibicao.rotulo} cor={exibicao.cor} />
                        <span className="text-xs text-muted-foreground">{STATUS_OPERACAO[op.status].rotulo}</span>
                      </div>
                    </TableCell>
                    <TableCell className="max-w-48 truncate text-xs" title={op.protocolo ?? undefined}>
                      {op.protocolo ?? '—'}
                    </TableCell>
                    <TableCell className="text-xs tabular-nums">{formatarDataHora(op.criadaEm)}</TableCell>
                    <TableCell className="text-xs tabular-nums">{formatarDataHora(op.atualizadaEm)}</TableCell>
                    <TableCell>
                      <Link
                        to={detalhe}
                        className="text-sm underline-offset-2 hover:underline"
                        aria-label={`Abrir operação de ${op.beneficiarioId} criada em ${formatarDataHora(op.criadaEm)}`}
                      >
                        Abrir
                      </Link>
                    </TableCell>
                  </TableRow>
                )
              })}
            </TableBody>
          </Table>

          <nav aria-label="Paginação" className="flex items-center justify-between gap-4 text-sm">
            <Button
              type="button"
              variant="outline"
              size="sm"
              disabled={dados.page <= 0}
              onClick={() => aplicar({ ...filtro, page: dados.page - 1 })}
            >
              Anterior
            </Button>
            <span>
              Página {dados.page + 1} de {Math.max(dados.totalPages, 1)} · {dados.totalElements} operações
            </span>
            <Button
              type="button"
              variant="outline"
              size="sm"
              disabled={dados.page + 1 >= dados.totalPages}
              onClick={() => aplicar({ ...filtro, page: dados.page + 1 })}
            >
              Próxima
            </Button>
          </nav>
        </>
      )}
    </section>
  )
}

/** Digitar não consulta; vale ao enviar. Remontado (key) quando a URL muda por fora, como o header. */
function FiltroBeneficiario({ inicial, onAplicar }: { inicial: string; onAplicar: (valor: string) => void }) {
  const [valor, setValor] = useState(inicial)
  function enviar(e: FormEvent) {
    e.preventDefault()
    onAplicar(valor.trim())
  }
  return (
    <form onSubmit={enviar} className="flex items-end gap-2">
      <div className="space-y-1.5">
        <Label htmlFor="filtro-beneficiario">Beneficiário</Label>
        <Input
          id="filtro-beneficiario"
          value={valor}
          onChange={(e) => setValor(e.target.value)}
          placeholder="Todos"
          className="w-48"
        />
      </div>
      <Button type="submit" variant="outline">
        Filtrar
      </Button>
    </form>
  )
}
