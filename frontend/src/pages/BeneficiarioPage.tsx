import { useQuery } from '@tanstack/react-query'
import { type FormEvent, useState } from 'react'
import { Link } from 'react-router'
import { listarAutorizacoes, listarConvenios } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'
import { useBeneficiarioAtual } from '@/app/useBeneficiarioAtual'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Card, CardAction, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Skeleton } from '@/components/ui/skeleton'
import { DialogAutorizacao } from '@/features/optin/DialogAutorizacao'
import { formatarDataHora } from '@/lib/format'

/** Tela 1 (spec 07, RF-01): busca do beneficiário, autorizações e opt-in. */
export function BeneficiarioPage() {
  const { beneficiarioId, trocar } = useBeneficiarioAtual()

  return (
    <div className="space-y-6">
      <section className="space-y-2">
        <h2 className="text-xl font-semibold">Beneficiário</h2>
        <BuscaBeneficiario key={beneficiarioId} inicial={beneficiarioId} onBuscar={trocar} />
        <p className="text-xs text-muted-foreground">
          Para simular cenários use prefixos REJ, INDISP, TIMEOUT, LENTO, RECUSA, INVALIDA no ID do beneficiário.
        </p>
      </section>
      {beneficiarioId && <Autorizacoes beneficiarioId={beneficiarioId} />}
    </div>
  )
}

function BuscaBeneficiario({ inicial, onBuscar }: { inicial: string; onBuscar: (id: string) => void }) {
  const [valor, setValor] = useState(inicial)

  function buscar(e: FormEvent) {
    e.preventDefault()
    onBuscar(valor)
  }

  return (
    <form onSubmit={buscar} className="flex max-w-md items-end gap-2" role="search">
      <div className="flex-1 space-y-1.5">
        <Label htmlFor="busca-beneficiario">ID do beneficiário</Label>
        <Input
          id="busca-beneficiario"
          value={valor}
          onChange={(e) => setValor(e.target.value)}
          autoComplete="off"
          placeholder="ex.: 12345678900"
        />
      </div>
      <Button type="submit">Buscar</Button>
    </form>
  )
}

function Autorizacoes({ beneficiarioId }: { beneficiarioId: string }) {
  const autorizacoes = useQuery({
    queryKey: qk.autorizacoes(beneficiarioId),
    queryFn: () => listarAutorizacoes(beneficiarioId),
  })
  const convenios = useQuery({ queryKey: qk.convenios(), queryFn: listarConvenios, staleTime: 10 * 60_000 })
  const nomeDoConvenio = (id: string) => convenios.data?.find((c) => c.convenioId === id)?.nome ?? id

  return (
    <Card>
      <CardHeader>
        <CardTitle>
          <h3>Autorizações</h3>
        </CardTitle>
        <CardDescription>Convênios em que o beneficiário autorizou a consulta da agenda.</CardDescription>
        <CardAction>
          <DialogAutorizacao beneficiarioId={beneficiarioId} />
        </CardAction>
      </CardHeader>
      <CardContent className="space-y-4">
        {autorizacoes.isPending && (
          <div aria-busy="true" aria-label="Carregando autorizações" className="space-y-2">
            <Skeleton className="h-5 w-2/3" />
            <Skeleton className="h-5 w-1/2" />
          </div>
        )}
        {autorizacoes.isError && (
          <ErrorAlert
            erro={autorizacoes.error}
            titulo="Não foi possível carregar as autorizações"
            acao={
              <Button type="button" size="sm" variant="outline" onClick={() => autorizacoes.refetch()}>
                Tentar novamente
              </Button>
            }
          />
        )}
        {autorizacoes.data?.length === 0 && (
          <p className="text-sm text-muted-foreground">
            Nenhuma autorização registrada. Registre uma autorização para consultar a agenda de descontos.
          </p>
        )}
        {autorizacoes.data && autorizacoes.data.length > 0 && (
          <>
            <ul aria-label="Autorizações registradas" className="divide-y rounded-md border">
              {autorizacoes.data.map((a) => (
                <li key={a.id} className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-sm">
                  <span className="font-medium">{nomeDoConvenio(a.convenioId)}</span>
                  <span className="text-muted-foreground">
                    Aceito em {formatarDataHora(a.aceitoEm)} · Termo {a.termoVersao}
                  </span>
                </li>
              ))}
            </ul>
            <Button asChild>
              <Link to={`/beneficiarios/${encodeURIComponent(beneficiarioId)}/agenda`}>Ver agenda</Link>
            </Button>
          </>
        )}
      </CardContent>
    </Card>
  )
}
