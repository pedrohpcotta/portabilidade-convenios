import { describe, expect, it } from 'vitest'
import { formatarData, formatarDataHora, formatarMoeda, somarValores } from './format'

/** O Intl usa espaço não separável entre o símbolo e o número. */
const normal = (s: string) => s.replace(/\u00a0/g, ' ')

describe('format', () => {
  it('formata moeda em BRL', () => {
    expect(normal(formatarMoeda(219.84))).toBe('R$ 219,84')
    expect(normal(formatarMoeda(1234.5))).toBe('R$ 1.234,50')
    expect(normal(formatarMoeda(0))).toBe('R$ 0,00')
  })

  it('soma valores sem erro de ponto flutuante (centavos)', () => {
    expect(somarValores([0.1, 0.2])).toBe(0.3)
    expect(somarValores([219.84, 344.61])).toBe(564.45)
    expect(somarValores([])).toBe(0)
  })

  it('formata data de negócio (LocalDate) sem deslocar o dia por fuso', () => {
    expect(formatarData('2027-01-05')).toBe('05/01/2027')
  })

  it('formata instante UTC no horário de São Paulo', () => {
    expect(formatarDataHora('2026-12-04T14:05:09Z')).toBe('04/12/2026 11:05:09')
  })
})
