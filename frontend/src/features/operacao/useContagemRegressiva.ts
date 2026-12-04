import { useEffect, useState } from 'react'

/** D61: segundos até o instante (arredondado para cima), atualizado a cada 1 s; null sem instante. */
export function useContagemRegressiva(instante: string | null): number | null {
  const [agora, setAgora] = useState(() => Date.now())

  useEffect(() => {
    if (!instante) return
    const timer = setInterval(() => setAgora(Date.now()), 1000)
    return () => clearInterval(timer)
  }, [instante])

  if (!instante) return null
  return Math.ceil((Date.parse(instante) - agora) / 1000)
}
