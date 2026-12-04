import { z } from "zod";

/** Mesmas regras do backend (OperacaoRequest): F-07. */
export const esquemaConta = z.object({
  banco: z.string().regex(/^\d{3}$/, "O banco tem 3 dígitos."),
  agencia: z.string().regex(/^\d{4}$/, "A agência tem 4 dígitos."),
  conta: z
    .string()
    .regex(
      /^\d{1,12}-\d$/,
      "Use o formato 12345-6 (até 12 dígitos, hífen e o dígito).",
    ),
});
export type ContaRecebimento = z.infer<typeof esquemaConta>;
