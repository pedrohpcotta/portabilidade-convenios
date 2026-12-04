package br.com.portabilidade.adapter.out.persistence;

import br.com.portabilidade.domain.operacao.EventoOperacao;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Domínio ↔ JPA do evento. O {@code detalhe} (Map do domínio) vira {@code jsonb} com o ObjectMapper do Spring
 * (Instant em ISO-8601). Na leitura, os valores voltam em tipos JSON: texto, Integer/Long, BigDecimal, List, Map.
 * O jsonb não preserva a ordem das chaves.
 */
@Component
class EventoMapper {

    private final ObjectMapper objectMapper;
    private final ObjectReader leitor;

    EventoMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.leitor = objectMapper.readerFor(new TypeReference<LinkedHashMap<String, Object>>() { })
                .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    }

    OperacaoEventoEntity paraEntidade(UUID operacaoId, EventoOperacao e) {
        return new OperacaoEventoEntity(operacaoId, e.tipo(), e.statusAnterior(), e.statusNovo(), e.origem(),
                json(e.detalhe()), e.ocorridoEm());
    }

    EventoOperacao paraDominio(OperacaoEventoEntity e) {
        try {
            Map<String, Object> detalhe = leitor.readValue(e.detalhe());
            return new EventoOperacao(e.tipo(), e.statusAnterior(), e.statusNovo(), e.origem(), detalhe,
                    e.ocorridoEm());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("detalhe inválido no evento " + e.id(), ex);
        }
    }

    private String json(Map<String, Object> detalhe) {
        try {
            return objectMapper.writeValueAsString(detalhe);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("detalhe de evento não serializável", ex);
        }
    }
}
