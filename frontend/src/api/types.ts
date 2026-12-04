import type { components } from './schema'

/** Aliases dos tipos gerados do OpenAPI (D52). Nenhum DTO é redigitado aqui. */
type Schemas = components['schemas']

export type Convenio = Schemas['Convenio']
export type AutorizacaoRequest = Schemas['AutorizacaoRequest']
export type AutorizacaoResponse = Schemas['AutorizacaoResponse']
export type AgendaConsultada = Schemas['AgendaConsultada']
export type ParcelaAgenda = Schemas['ParcelaAgenda']
export type OperacaoRequest = Schemas['OperacaoRequest']
export type OperacaoResponse = Schemas['OperacaoResponse']
export type EventoResponse = Schemas['EventoResponse']
export type OperacaoResumo = Schemas['OperacaoResumoResponse']
export type PaginaOperacoes = Schemas['PaginaResponse']
export type ItemCarteira = Schemas['CarteiraItemResponse']
export type Configuracao = Schemas['ConfiguracaoResponse']
export type ProblemDetail = Schemas['ProblemDetail']
export type ErroDeCampo = Schemas['ErroDeCampo']
export type MotivoRejeicao = Schemas['MotivoRejeicao']

export type ErrorCode = NonNullable<ProblemDetail['code']>
export type MotivoInelegibilidade = NonNullable<ParcelaAgenda['motivoInelegibilidade']>
export type StatusParcela = ParcelaAgenda['status']
export type StatusOperacao = OperacaoResponse['status']
export type StatusExibicao = OperacaoResponse['statusExibicao']

/** D55: código só do cliente, para falha de rede (sem resposta HTTP). */
export type ApiErrorCode = ErrorCode | 'REDE_INDISPONIVEL'
export type TipoEvento = EventoResponse['tipo']
export type AcaoOperacao = OperacaoResponse['acoesDisponiveis'][number]
