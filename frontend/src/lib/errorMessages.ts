import { ApiError } from '@/api/client'
import type { ApiErrorCode, MotivoInelegibilidade, MotivoRejeicao } from '@/api/types'

/**
 * Mensagens amigáveis por código de erro da API (spec 05 §Catálogo) e do cliente (D55). O tipo `Record` faz o `tsc`
 * falhar se faltar um código do schema gerado; o teste confere direto contra o openapi.json.
 */
export const MENSAGENS_ERRO: Record<ApiErrorCode, string> = {
  VALIDACAO: 'Alguns dados estão inválidos. Confira os campos destacados.',
  ACEITE_TERMO_OBRIGATORIO: 'Para continuar, é preciso aceitar o termo de autorização.',
  IDEMPOTENCY_KEY_OBRIGATORIA: 'Não foi possível identificar a solicitação. Recarregue a página e tente de novo.',
  AUTORIZACAO_AUSENTE: 'O beneficiário ainda não autorizou a consulta da agenda neste convênio.',
  OPERACAO_NAO_ENCONTRADA: 'Operação não encontrada.',
  PARCELA_EM_OUTRA_OPERACAO: 'Uma das parcelas já está em outra operação de portabilidade em andamento.',
  ACAO_NAO_PERMITIDA: 'Esta ação não é permitida no status atual da operação.',
  IDEMPOTENCY_KEY_REUTILIZADA:
    'Esta solicitação já foi enviada com outros dados. Recarregue a página e monte a operação de novo.',
  PARCELA_INELEGIVEL: 'Uma ou mais parcelas não são mais elegíveis. Atualize a agenda e refaça a seleção.',
  PARCELAS_VAZIAS: 'Selecione ao menos uma parcela.',
  PARCELA_DUPLICADA: 'A mesma parcela foi selecionada mais de uma vez.',
  CENTRAL_RESPOSTA_INVALIDA: 'A Central de Convênios respondeu de forma inesperada. Tente novamente em instantes.',
  CENTRAL_INDISPONIVEL: 'A Central de Convênios está indisponível no momento. Tente novamente em instantes.',
  CENTRAL_TIMEOUT: 'A Central de Convênios demorou para responder. Tente novamente em instantes.',
  ERRO_INTERNO: 'Ocorreu um erro interno. Se persistir, informe o código para suporte.',
  REDE_INDISPONIVEL: 'Sem conexão com o servidor. Verifique sua rede e tente novamente.',
}

/** Motivos de rejeição que podem chegar em `motivoRejeicao` (spec 04, D54). */
export const MENSAGENS_MOTIVO_REJEICAO: Record<MotivoRejeicao, string> = {
  MARGEM_CONSIGNAVEL_INSUFICIENTE: 'Margem consignável insuficiente.',
  PARCELA_LIQUIDADA_PELO_CEDENTE: 'A parcela já foi liquidada pelo credor atual.',
  DIVERGENCIA_DADOS_BANCARIOS: 'Divergência nos dados bancários da conta de recebimento.',
  CEDENTE_NAO_ANUIU: 'O credor atual não concordou com a portabilidade.',
  PARCELA_INDISPONIVEL: 'A parcela não estava mais disponível para portabilidade na Central.',
  ASSINATURA_OPERACAO_INVALIDA: 'A Central não reconheceu a assinatura da operação.',
  IDEMPOTENCY_KEY_REUTILIZADA: 'A Central recusou o envio por conflito de identificação da solicitação.',
}

/** Motivos de inelegibilidade da agenda (CA-02.3), usados no tooltip. */
export const MENSAGENS_INELEGIBILIDADE: Record<MotivoInelegibilidade, string> = {
  EM_OPERACAO_LOCAL: 'Já faz parte de uma operação de portabilidade nesta plataforma (em andamento ou concluída).',
  STATUS_NAO_ABERTA: 'A parcela não está aberta na Central (em portabilidade, portada ou liquidada).',
  DATA_PASSADA: 'A data de desconto já passou.',
}

const GENERICA = 'Ocorreu um erro inesperado. Tente novamente.'

function temChave<K extends string>(mapa: Record<K, string>, chave: string | undefined): chave is K {
  return chave !== undefined && Object.hasOwn(mapa, chave)
}

/** Mensagem para o usuário: código mapeado → `detail` do ProblemDetail → genérica. */
export function mensagemAmigavel(erro: unknown): string {
  if (!(erro instanceof ApiError)) return GENERICA
  if (temChave(MENSAGENS_ERRO, erro.code)) return MENSAGENS_ERRO[erro.code]
  return erro.detail ?? GENERICA
}

export function mensagemMotivoRejeicao(motivo: string): string {
  return temChave(MENSAGENS_MOTIVO_REJEICAO, motivo)
    ? MENSAGENS_MOTIVO_REJEICAO[motivo]
    : `Rejeitada pela Central (motivo: ${motivo}).`
}

export function mensagemInelegibilidade(motivo: MotivoInelegibilidade): string {
  return MENSAGENS_INELEGIBILIDADE[motivo]
}

/** Tipos de erro de integração gravados na trilha (`ErrosDaCentral` no backend), para o alerta de FALHA_ENVIO (D59). */
export const MENSAGENS_ERRO_INTEGRACAO: Record<string, string> = {
  CENTRAL_INDISPONIVEL: 'A Central de Convênios ficou indisponível em todas as tentativas de envio.',
  CENTRAL_TIMEOUT: 'A Central de Convênios não respondeu a tempo nas tentativas de envio.',
  CENTRAL_RESPOSTA_INVALIDA: 'A Central de Convênios respondeu de forma inválida (assinatura ou formato).',
  CENTRAL_ERRO_CLIENTE: 'A Central de Convênios recusou a requisição de envio.',
}

/** `CENTRAL_REJEICAO:<codigo>` usa o motivo; tipo desconhecido cai na `mensagem` gravada. */
export function mensagemErroIntegracao(erro: { tipo: string; mensagem?: string | null }): string {
  if (erro.tipo.startsWith('CENTRAL_REJEICAO:'))
    return mensagemMotivoRejeicao(erro.tipo.slice('CENTRAL_REJEICAO:'.length))
  if (temChave(MENSAGENS_ERRO_INTEGRACAO, erro.tipo)) return MENSAGENS_ERRO_INTEGRACAO[erro.tipo]
  return erro.mensagem ?? GENERICA
}
