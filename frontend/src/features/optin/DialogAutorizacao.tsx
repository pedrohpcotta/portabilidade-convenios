import { zodResolver } from '@hookform/resolvers/zod'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Controller, useForm } from 'react-hook-form'
import { toast } from 'sonner'
import { z } from 'zod'
import { listarConvenios, registrarAutorizacao } from '@/api/endpoints'
import { qk } from '@/api/queryKeys'
import { ErrorAlert } from '@/components/ErrorAlert'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
  DialogTrigger,
} from '@/components/ui/dialog'
import { Label } from '@/components/ui/label'
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select'
import { useConfiguracao } from '@/features/configuracao/useConfiguracao'

const esquema = z.object({
  convenioId: z.string().min(1, 'Selecione o convênio.'),
  aceiteTermo: z.boolean().refine((v) => v, 'É preciso aceitar o termo para continuar.'),
})
type Formulario = z.infer<typeof esquema>
const VAZIO: Formulario = { convenioId: '', aceiteTermo: false }

/** Opt-in (RF-01): consentimento explícito para consultar a agenda de um convênio. */
export function DialogAutorizacao({ beneficiarioId }: { beneficiarioId: string }) {
  const [aberto, setAberto] = useState(false)
  const queryClient = useQueryClient()
  const configuracao = useConfiguracao()
  const convenios = useQuery({ queryKey: qk.convenios(), queryFn: listarConvenios, staleTime: 10 * 60_000 })
  const form = useForm<Formulario>({ resolver: zodResolver(esquema), defaultValues: VAZIO })
  const { errors } = form.formState

  const registrar = useMutation({
    mutationFn: (dados: Formulario) =>
      registrarAutorizacao({ beneficiarioId, convenioId: dados.convenioId, aceiteTermo: dados.aceiteTermo }),
    meta: { erroTratadoLocalmente: true },
    onSuccess: async (resposta) => {
      if (resposta.status === 201) toast.success('Autorização registrada.')
      else toast.info('Esta autorização já estava registrada.')
      await queryClient.invalidateQueries({ queryKey: qk.autorizacoes(beneficiarioId) })
      setAberto(false)
    },
  })

  function mudarAberto(novo: boolean) {
    setAberto(novo)
    if (!novo) {
      form.reset(VAZIO)
      registrar.reset()
    }
  }

  return (
    <Dialog open={aberto} onOpenChange={mudarAberto}>
      <DialogTrigger asChild>
        <Button type="button">Registrar autorização</Button>
      </DialogTrigger>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Registrar autorização</DialogTitle>
          <DialogDescription>Beneficiário {beneficiarioId}</DialogDescription>
        </DialogHeader>

        <form
          noValidate
          className="space-y-4"
          onSubmit={form.handleSubmit((dados) => registrar.mutate(dados))}
        >
          <div className="space-y-1.5">
            <Label htmlFor="convenio">Convênio</Label>
            <NativeSelect
              id="convenio"
              className="w-full"
              aria-invalid={errors.convenioId ? true : undefined}
              aria-describedby={errors.convenioId ? 'convenio-erro' : undefined}
              disabled={convenios.isPending}
              {...form.register('convenioId')}
            >
              <NativeSelectOption value="">
                {convenios.isPending ? 'Carregando convênios…' : 'Selecione o convênio'}
              </NativeSelectOption>
              {convenios.data?.map((c) => (
                <NativeSelectOption key={c.convenioId} value={c.convenioId}>
                  {c.nome}
                </NativeSelectOption>
              ))}
            </NativeSelect>
            {errors.convenioId && (
              <p id="convenio-erro" className="text-sm text-destructive">
                {errors.convenioId.message}
              </p>
            )}
            {convenios.isError && (
              <ErrorAlert
                erro={convenios.error}
                titulo="Não foi possível carregar os convênios"
                acao={
                  <Button type="button" size="sm" variant="outline" onClick={() => convenios.refetch()}>
                    Tentar novamente
                  </Button>
                }
              />
            )}
          </div>

          <p className="rounded-md bg-muted p-3 text-sm text-muted-foreground">
            Ao aceitar, você autoriza a plataforma a consultar, junto à Central de Convênios, a sua agenda de
            descontos consignados neste convênio, exclusivamente para a portabilidade das parcelas.
            {configuracao.data && (
              <span className="mt-1 block text-xs">
                Termo de consentimento, versão {configuracao.data.termoVersao}.
              </span>
            )}
          </p>

          <div className="space-y-1.5">
            <div className="flex items-start gap-2">
              <Controller
                control={form.control}
                name="aceiteTermo"
                render={({ field }) => (
                  <Checkbox
                    id="aceite-termo"
                    ref={field.ref}
                    checked={field.value}
                    onCheckedChange={(v) => field.onChange(v === true)}
                    onBlur={field.onBlur}
                    aria-invalid={errors.aceiteTermo ? true : undefined}
                    aria-describedby={errors.aceiteTermo ? 'aceite-erro' : undefined}
                  />
                )}
              />
              <Label htmlFor="aceite-termo" className="leading-snug font-normal">
                Autorizo a consulta da minha agenda de descontos para fins de portabilidade.
              </Label>
            </div>
            {errors.aceiteTermo && (
              <p id="aceite-erro" className="text-sm text-destructive">
                {errors.aceiteTermo.message}
              </p>
            )}
          </div>

          {registrar.isError && <ErrorAlert erro={registrar.error} titulo="Autorização não registrada" />}

          <DialogFooter>
            <Button type="button" variant="outline" onClick={() => mudarAberto(false)}>
              Cancelar
            </Button>
            <Button type="submit" disabled={registrar.isPending}>
              {registrar.isPending ? 'Registrando…' : 'Autorizar'}
            </Button>
          </DialogFooter>
        </form>
      </DialogContent>
    </Dialog>
  )
}
