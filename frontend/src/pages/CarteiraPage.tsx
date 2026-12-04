import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router'
import { consultarCarteira } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'
import { useBeneficiarioAtual } from '@/app/useBeneficiarioAtual'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Skeleton } from '@/components/ui/skeleton'
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table'
import { formatarData, formatarDataHora, formatarMoeda } from '@/lib/format'

/** Tela 6 (RF-07): parcelas portadas do beneficiário atual. */
export function CarteiraPage() {
  const { beneficiarioId } = useBeneficiarioAtual()
  const carteira = useQuery({
    queryKey: qk.carteira(beneficiarioId),
    queryFn: () => consultarCarteira(beneficiarioId),
    enabled: beneficiarioId !== '',
  })

  return (
    <section className="space-y-4">
      <h2 className="text-xl font-semibold">Carteira</h2>
      {!beneficiarioId && (
        <p className="text-sm text-muted-foreground">
          Informe um beneficiário no campo “Beneficiário atual” para ver a carteira.
        </p>
      )}
      {beneficiarioId && <p className="text-sm text-muted-foreground">Beneficiário {beneficiarioId}</p>}
      {beneficiarioId && carteira.isPending && <Skeleton className="h-40 w-full" />}
      {carteira.isError && (
        <ErrorAlert
          erro={carteira.error}
          titulo="Não foi possível carregar a carteira"
          acao={
            <Button type="button" size="sm" variant="outline" onClick={() => carteira.refetch()}>
              Tentar novamente
            </Button>
          }
        />
      )}
      {carteira.data?.length === 0 && (
        <p className="text-sm text-muted-foreground">Nenhuma parcela portada para este beneficiário.</p>
      )}
      {carteira.data && carteira.data.length > 0 && (
        <Table>
          <TableHeader>
            <TableRow>
              <TableHead>Parcela</TableHead>
              <TableHead>Convênio</TableHead>
              <TableHead>Desconto em</TableHead>
              <TableHead className="text-right">Valor</TableHead>
              <TableHead>Conta de recebimento</TableHead>
              <TableHead>Incluída em</TableHead>
              <TableHead>
                <span className="sr-only">Operação</span>
              </TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {carteira.data.map((item) => (
              <TableRow key={item.parcelaId}>
                <TableCell className="text-xs">{item.parcelaId}</TableCell>
                <TableCell>{item.convenioId}</TableCell>
                <TableCell>{formatarData(item.dataDesconto)}</TableCell>
                <TableCell className="text-right tabular-nums">{formatarMoeda(item.valor)}</TableCell>
                <TableCell>
                  {item.contaRecebimento.banco} · ag. {item.contaRecebimento.agencia} · conta{' '}
                  {item.contaRecebimento.contaMascarada}
                </TableCell>
                <TableCell className="text-xs tabular-nums">{formatarDataHora(item.incluidaEm)}</TableCell>
                <TableCell>
                  <Link
                    to={`/operacoes/${encodeURIComponent(item.operacaoId)}`}
                    className="text-sm underline-offset-2 hover:underline"
                  >
                    Ver operação
                  </Link>
                </TableCell>
              </TableRow>
            ))}
          </TableBody>
        </Table>
      )}
    </section>
  )
}
