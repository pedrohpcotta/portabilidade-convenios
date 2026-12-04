export function EmConstrucao({ titulo }: { titulo: string }) {
  return (
    <section>
      <h2 className="text-xl font-semibold">{titulo}</h2>
      <p className="text-muted-foreground">Disponível na próxima fase.</p>
    </section>
  )
}
