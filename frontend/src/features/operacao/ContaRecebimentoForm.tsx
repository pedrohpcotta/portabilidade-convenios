import { zodResolver } from "@hookform/resolvers/zod";
import { useEffect, type ReactNode } from "react";
import { useForm } from "react-hook-form";
import { esquemaConta, type ContaRecebimento } from "./contaRecebimento";
import type { ErroDeCampo } from "@/api/types";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

type Campo = keyof ContaRecebimento;

const CAMPOS: {
  nome: Campo;
  rotulo: string;
  placeholder: string;
  inputMode: "numeric" | "text";
}[] = [
  { nome: "banco", rotulo: "Banco", placeholder: "341", inputMode: "numeric" },
  {
    nome: "agencia",
    rotulo: "Agência",
    placeholder: "1234",
    inputMode: "numeric",
  },
  { nome: "conta", rotulo: "Conta", placeholder: "56789-0", inputMode: "text" },
];

/** Conta de recebimento. Os `errors[]` de um 400 VALIDACAO do backend vão para os campos (`contaRecebimento.x`). */
export function ContaRecebimentoForm({
  onConfirmar,
  errosDoServidor,
  rodape,
}: {
  onConfirmar: (conta: ContaRecebimento) => void;
  errosDoServidor: ErroDeCampo[];
  rodape: ReactNode;
}) {
  const form = useForm<ContaRecebimento>({
    resolver: zodResolver(esquemaConta),
    defaultValues: { banco: "", agencia: "", conta: "" },
  });
  const { errors } = form.formState;

  useEffect(() => {
    for (const e of errosDoServidor) {
      const campo = e.field.replace(/^contaRecebimento\./, "") as Campo;
      if (CAMPOS.some((c) => c.nome === campo))
        form.setError(campo, { type: "server", message: e.message });
    }
  }, [errosDoServidor, form]);

  return (
    <form
      noValidate
      className="space-y-4"
      onSubmit={form.handleSubmit(onConfirmar)}
    >
      <fieldset className="grid gap-4 sm:grid-cols-3">
        <legend className="mb-2 text-sm font-medium">
          Conta de recebimento
        </legend>
        {CAMPOS.map((c) => {
          const erro = errors[c.nome];
          return (
            <div key={c.nome} className="space-y-1.5">
              <Label htmlFor={`conta-${c.nome}`}>{c.rotulo}</Label>
              <Input
                id={`conta-${c.nome}`}
                inputMode={c.inputMode}
                placeholder={c.placeholder}
                autoComplete="off"
                aria-invalid={erro ? true : undefined}
                aria-describedby={erro ? `conta-${c.nome}-erro` : undefined}
                {...form.register(c.nome)}
              />
              {erro && (
                <p
                  id={`conta-${c.nome}-erro`}
                  className="text-sm text-destructive"
                >
                  {erro.message}
                </p>
              )}
            </div>
          );
        })}
      </fieldset>
      {rodape}
    </form>
  );
}
