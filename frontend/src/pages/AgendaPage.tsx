import { useQuery } from '@tanstack/react-query'
import { Info } from 'lucide-react'
import { useMemo, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { ApiError } from '@/api/client'
import { consultarAgenda } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'
import type { ParcelaAgenda } from '@/api/types'
import { BadgeStatus } from '@/components/BadgeStatus'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { Skeleton } from '@/components/ui/skeleton'
import {
  Table,
  TableBody,
  TableCaption,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { Tooltip, TooltipContent, TooltipTrigger } from '@/components/ui/tooltip'
import { mensagemInelegibilidade } from '@/lib/errorMessages'
import { formatarData, formatarDataHora, formatarMoeda, somarValores } from '@/lib/format'
import { STATUS_PARCELA } from '@/lib/statusMapping'
import type { EstadoNovaOperacao } from './NovaOperacaoPage'

/** Tela 2 (spec 07, RF-02): agenda com elegibilidade, seleção e total. */
export function AgendaPage() {
  const { beneficiarioId = '' } = useParams()
  const agenda = useQuery({ queryKey: qk.agenda(beneficiarioId), queryFn: () => consultarAgenda(beneficiarioId) })

  return (
    <div className="space-y-4 pb-24">
      <div className="flex flex-wrap items-baseline justify-between gap-2">
        <h2 className="text-xl font-semibold">Agenda de descontos</h2>
        <p className="text-sm text-muted-foreground">
          Beneficiário {beneficiarioId}
          {agenda.data && ` · consultada em ${formatarDataHora(agenda.data.consultadaEm)}`}
        </p>
      </div>

      {agenda.isPending && (
        <div aria-busy="true" aria-label="Carregando agenda" className="space-y-2">
          {Array.from({ length: 6 }, (_, i) => (
            <Skeleton key={i} className="h-9 w-full" />
          ))}
        </div>
      )}
      {agenda.isError && (
        <ErroDaAgenda erro={agenda.error} beneficiarioId={beneficiarioId} tentarDeNovo={() => agenda.refetch()} />
      )}
      {agenda.data?.parcelas.length === 0 && (
        <p className="text-muted-foreground">Nenhuma parcela na agenda deste beneficiário.</p>
      )}
      {agenda.data && agenda.data.parcelas.length > 0 && (
        // key: nova consulta da agenda recomeça a seleção (parcelas podem ter mudado de elegibilidade)
        <TabelaAgenda key={agenda.dataUpdatedAt} beneficiarioId={beneficiarioId} parcelas={agenda.data.parcelas} />
      )}
    </div>
  )
}

function ErroDaAgenda(props: { erro: unknown; beneficiarioId: string; tentarDeNovo: () => void }) {
  const semAutorizacao = props.erro instanceof ApiError && props.erro.code === 'AUTORIZACAO_AUSENTE'
  return (
    <ErrorAlert
      erro={props.erro}
      titulo="Não foi possível carregar a agenda"
      acao={
        semAutorizacao ? (
          <Button asChild size="sm">
            <Link to={`/?beneficiarioId=${encodeURIComponent(props.beneficiarioId)}`}>Registrar autorização</Link>
          </Button>
        ) : (
          <Button type="button" size="sm" variant="outline" onClick={props.tentarDeNovo}>
            Tentar novamente
          </Button>
        )
      }
    />
  )
}

function TabelaAgenda({ beneficiarioId, parcelas }: { beneficiarioId: string; parcelas: ParcelaAgenda[] }) {
  const navigate = useNavigate()
  const [selecionadas, setSelecionadas] = useState<ReadonlySet<string>>(new Set())
  const elegiveis = useMemo(() => parcelas.filter((p) => p.elegivel), [parcelas])
  const escolhidas = parcelas.filter((p) => selecionadas.has(p.parcelaId))
  const total = somarValores(escolhidas.map((p) => p.valor))
  const todas = elegiveis.length > 0 && escolhidas.length === elegiveis.length

  function alternar(parcelaId: string, marcada: boolean) {
    setSelecionadas((atual) => {
      const nova = new Set(atual)
      if (marcada) nova.add(parcelaId)
      else nova.delete(parcelaId)
      return nova
    })
  }

  function portar() {
    const estado: EstadoNovaOperacao = { parcelas: escolhidas }
    navigate(`/beneficiarios/${encodeURIComponent(beneficiarioId)}/operacoes/nova`, { state: estado })
  }

  return (
    <>
      <Table>
        <TableCaption className="sr-only">
          Agenda de descontos do beneficiário {beneficiarioId}. Marque as parcelas elegíveis para portar.
        </TableCaption>
        <TableHeader>
          <TableRow>
            <TableHead className="w-10">
              <Checkbox
                aria-label="Selecionar todas as parcelas elegíveis"
                disabled={elegiveis.length === 0}
                checked={todas ? true : escolhidas.length > 0 ? 'indeterminate' : false}
                onCheckedChange={() =>
                  setSelecionadas(todas ? new Set() : new Set(elegiveis.map((p) => p.parcelaId)))
                }
              />
            </TableHead>
            <TableHead>Convênio</TableHead>
            <TableHead>Data de desconto</TableHead>
            <TableHead className="text-right">Valor</TableHead>
            <TableHead>Credor atual</TableHead>
            <TableHead>Status</TableHead>
            <TableHead>Elegibilidade</TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          {parcelas.map((p) => (
            <LinhaParcela
              key={p.parcelaId}
              parcela={p}
              marcada={selecionadas.has(p.parcelaId)}
              onAlternar={(m) => alternar(p.parcelaId, m)}
            />
          ))}
        </TableBody>
      </Table>

      <footer className="fixed inset-x-0 bottom-0 border-t bg-background/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-4 px-6 py-3">
          <p role="status" aria-live="polite" aria-label="Resumo da seleção" className="text-sm">
            {escolhidas.length === 1 ? '1 parcela selecionada' : `${escolhidas.length} parcelas selecionadas`}
            {' · '}
            <span className="font-semibold">Total {formatarMoeda(total)}</span>
          </p>
          <Button type="button" disabled={escolhidas.length === 0} onClick={portar}>
            Portar selecionadas
          </Button>
        </div>
      </footer>
    </>
  )
}

function LinhaParcela(props: { parcela: ParcelaAgenda; marcada: boolean; onAlternar: (marcada: boolean) => void }) {
  const p = props.parcela
  const status = STATUS_PARCELA[p.status]
  return (
    <TableRow data-state={props.marcada ? 'selected' : undefined} className={p.elegivel ? '' : 'opacity-70'}>
      <TableCell>
        <Checkbox
          aria-label={`Selecionar parcela de ${formatarData(p.dataDesconto)} no valor de ${formatarMoeda(p.valor)}`}
          disabled={!p.elegivel}
          checked={props.marcada}
          onCheckedChange={(v) => props.onAlternar(v === true)}
        />
      </TableCell>
      <TableCell>{p.convenioNome}</TableCell>
      <TableCell>{formatarData(p.dataDesconto)}</TableCell>
      <TableCell className="text-right tabular-nums">{formatarMoeda(p.valor)}</TableCell>
      <TableCell>{p.credorAtual}</TableCell>
      <TableCell>
        <BadgeStatus rotulo={status.rotulo} cor={status.cor} />
      </TableCell>
      <TableCell>
        {p.elegivel ? (
          <span className="text-sm text-emerald-700 dark:text-emerald-300">Elegível</span>
        ) : (
          <span className="inline-flex items-center gap-1 text-sm text-muted-foreground">
            Inelegível
            {p.motivoInelegibilidade && (
              // checkbox desabilitado não recebe foco nem hover: o motivo fica num gatilho focável ao lado
              <Tooltip>
                <TooltipTrigger asChild>
                  <button
                    type="button"
                    aria-label="Por que esta parcela não é elegível?"
                    className="rounded-full p-0.5 hover:bg-muted focus-visible:ring-2 focus-visible:ring-ring focus-visible:outline-none"
                  >
                    <Info className="size-4" aria-hidden="true" />
                  </button>
                </TooltipTrigger>
                <TooltipContent>{mensagemInelegibilidade(p.motivoInelegibilidade)}</TooltipContent>
              </Tooltip>
            )}
          </span>
        )}
      </TableCell>
    </TableRow>
  )
}
