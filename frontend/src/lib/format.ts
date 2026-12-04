const moeda = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })
const dataHora = new Intl.DateTimeFormat('pt-BR', {
  timeZone: 'America/Sao_Paulo',
  day: '2-digit',
  month: '2-digit',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
  hour12: false,
})

export function formatarMoeda(valor: number): string {
  return moeda.format(valor)
}

/** Soma em centavos inteiros: o JSON traz `number` com 2 casas, e 0.1 + 0.2 não pode virar 0.30000000000000004. */
export function somarValores(valores: readonly number[]): number {
  return valores.reduce((total, v) => total + Math.round(v * 100), 0) / 100
}

/** `LocalDate` (yyyy-MM-dd) → dd/MM/yyyy, sem passar por `Date` (que deslocaria o dia pelo fuso). */
export function formatarData(data: string): string {
  const [ano, mes, dia] = data.split('-')
  return `${dia}/${mes}/${ano}`
}

/** `Instant` UTC (ISO-8601) → dd/MM/yyyy HH:mm:ss em America/Sao_Paulo. */
export function formatarDataHora(instante: string): string {
  return dataHora.format(new Date(instante)).replace(',', '')
}

const hora = new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Sao_Paulo', timeStyle: 'medium' })

/** `Instant` UTC → HH:mm:ss em America/Sao_Paulo (trilha de auditoria). */
export function formatarHora(instante: string): string {
  return hora.format(new Date(instante))
}
