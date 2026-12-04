import { Badge } from '@/components/ui/badge'
import type { CorStatus } from '@/lib/statusMapping'
import { cn } from '@/lib/utils'

const CLASSES: Record<CorStatus, string> = {
  amarelo: 'bg-amber-100 text-amber-900 dark:bg-amber-900/30 dark:text-amber-200',
  verde: 'bg-emerald-100 text-emerald-900 dark:bg-emerald-900/30 dark:text-emerald-200',
  vermelho: 'bg-red-100 text-red-900 dark:bg-red-900/30 dark:text-red-200',
  laranja: 'bg-orange-100 text-orange-900 dark:bg-orange-900/30 dark:text-orange-200',
  cinza: 'bg-muted text-muted-foreground',
}

/** Badge colorido por status (cores da spec 07). */
export function BadgeStatus({ rotulo, cor }: { rotulo: string; cor: CorStatus }) {
  return <Badge className={cn('font-medium', CLASSES[cor])}>{rotulo}</Badge>
}
