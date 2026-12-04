/**
 * Credor cessionário mostrado antes de a operação existir (spec 07, tela 3). Nenhum endpoint o expõe antes da
 * criação; o valor real vem no `OperacaoResponse` (D66). Mesmo default de `app.credor-cessionario` do backend.
 */
export const CREDOR_CESSIONARIO: string =
  import.meta.env.VITE_CREDOR_CESSIONARIO ?? "NOVA-CREDORA-SA";
