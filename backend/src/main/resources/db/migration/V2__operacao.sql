-- V2__operacao.sql — copiado literalmente de specs/03-domain-model.md §Schema (Flyway)
create table operacao (
  id uuid primary key,
  idempotency_key varchar(64) not null unique,
  request_hash char(64) not null,
  beneficiario_id varchar(64) not null,
  credor_cessionario varchar(64) not null,
  conta_banco char(3) not null,
  conta_agencia char(4) not null,
  conta_numero varchar(16) not null,
  protocolo varchar(64) unique,
  status varchar(20) not null,
  motivo_rejeicao varchar(255),
  tentativas_envio int not null default 0,
  tentativas_consulta int not null default 0,
  proxima_tentativa_em timestamptz,
  prazo_consulta_ate timestamptz,
  criada_em timestamptz not null,
  atualizada_em timestamptz not null,
  version bigint not null default 0
);
create index ix_operacao_worker on operacao (status, proxima_tentativa_em);
create index ix_operacao_beneficiario on operacao (beneficiario_id, criada_em desc);

create table operacao_parcela (
  operacao_id uuid not null references operacao(id),
  parcela_id varchar(64) not null,
  convenio_id varchar(64) not null,
  valor numeric(15,2) not null,
  data_desconto date not null,
  ativa boolean not null default true,
  primary key (operacao_id, parcela_id)
);
-- uma parcela só pode estar em UMA operação ativa
create unique index uk_parcela_ativa on operacao_parcela (parcela_id) where ativa;
