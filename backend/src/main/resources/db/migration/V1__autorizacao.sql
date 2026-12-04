-- V1__autorizacao.sql — copiado literalmente de specs/03-domain-model.md §Schema (Flyway)
create table autorizacao (
  id uuid primary key,
  beneficiario_id varchar(64) not null,
  convenio_id varchar(64) not null,
  autorizacao_central_id varchar(64) not null,
  termo_versao varchar(16) not null,
  aceito_em timestamptz not null,
  canal varchar(16) not null,
  status varchar(16) not null,
  constraint uk_autorizacao unique (beneficiario_id, convenio_id)
);
