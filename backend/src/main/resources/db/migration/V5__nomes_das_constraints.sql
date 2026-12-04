-- D31: a aplicação identifica a violação de unicidade pelo NOME da constraint (D30). As uniques declaradas inline
-- na V2/V4 receberam nomes gerados pelo Postgres; aqui ganham nomes explícitos (sem editar as migrations já
-- aplicadas, por causa do checksum do Flyway).
alter table operacao rename constraint operacao_idempotency_key_key to uk_operacao_idempotency_key;
alter table operacao rename constraint operacao_protocolo_key to uk_operacao_protocolo;
alter table carteira_recebivel rename constraint carteira_recebivel_parcela_id_key to uk_carteira_parcela;
