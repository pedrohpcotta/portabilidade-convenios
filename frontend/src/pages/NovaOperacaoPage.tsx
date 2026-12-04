import { Link, Navigate, useLocation, useParams } from 'react-router'
import type { ParcelaAgenda } from '@/api/types'
import { Button } from '@/components/ui/button'
import { formatarData, formatarMoeda, somarValores } from '@/lib/format'

/** O que a agenda passa para a tela de nova operação, pelo state da rota (spec 07, tela 3). */
export interface EstadoNovaOperacao {
  parcelas: ParcelaAgenda[]
}

/** Placeholder até a Fase 7: mostra o que chegou da agenda. Sem state, volta para a agenda (spec 07). */
export function NovaOperacaoPage() {
  const { beneficiarioId = '' } = useParams()
  const estado = useLocation().state as EstadoNovaOperacao | null
  const agenda = `/beneficiarios/${encodeURIComponent(beneficiarioId)}/agenda`

  if (!estado?.parcelas?.length) return <Navigate to={agenda} replace />

  const total = somarValores(estado.parcelas.map((p) => p.valor))
  return (
    <section className="space-y-4">
      <h2 className="text-xl font-semibold">Nova operação</h2>
      <ul className="divide-y rounded-md border text-sm">
        {estado.parcelas.map((p) => (
          <li key={p.parcelaId} className="flex justify-between px-3 py-2">
            <span>
              {p.convenioNome} · {formatarData(p.dataDesconto)}
            </span>
            <span className="tabular-nums">{formatarMoeda(p.valor)}</span>
          </li>
        ))}
      </ul>
      <p className="font-medium">
        {estado.parcelas.length} parcela(s) · Total {formatarMoeda(total)}
      </p>
      <p className="text-sm text-muted-foreground">
        A confirmação da portabilidade (conta de recebimento e envio) chega na próxima fase.
      </p>
      <Button asChild variant="outline">
        <Link to={agenda}>Voltar para a agenda</Link>
      </Button>
    </section>
  )
}
