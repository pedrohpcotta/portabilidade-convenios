package br.com.portabilidade.config;

import br.com.portabilidade.adapter.in.scheduler.ConsultaStatusWorker;
import br.com.portabilidade.adapter.in.scheduler.EnvioOperacaoWorker;
import br.com.portabilidade.adapter.in.scheduler.WorkersAsync;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

/**
 * Agendamento dos workers e executor do envio imediato, só com {@code app.workers.enabled} (D45). Os intervalos vêm
 * tipados de {@link AppProperties}; o primeiro ciclo espera um poll.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.workers.enabled", havingValue = "true")
@EnableScheduling
@EnableAsync
public class WorkersConfig implements SchedulingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WorkersConfig.class);

    private final AppProperties props;
    private final EnvioOperacaoWorker envio;
    private final ConsultaStatusWorker consulta;

    WorkersConfig(AppProperties props, EnvioOperacaoWorker envio, ConsultaStatusWorker consulta) {
        this.props = props;
        this.envio = envio;
        this.consulta = consulta;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        var poll = props.workers().pollInterval();
        registrar.addFixedDelayTask(new FixedDelayTask(tarefa(envio.toString(), envio::processarLote), poll, poll));
        registrar.addFixedDelayTask(new FixedDelayTask(tarefa(consulta.toString(), consulta::processarLote), poll,
                poll));
    }

    /** Runnable com nome legível (aparece no ScheduledTaskHolder e nos logs). */
    private static Runnable tarefa(String nome, Runnable corpo) {
        return new Runnable() {
            @Override
            public void run() {
                corpo.run();
            }

            @Override
            public String toString() {
                return nome;
            }
        };
    }

    /**
     * D46: poucas threads e fila curta; na rejeição descarta, porque o scheduler pega a operação em até um poll. O MDC
     * de quem disparou (correlationId do POST) segue para a thread do envio.
     */
    @Bean(name = WorkersAsync.EXECUTOR)
    ThreadPoolTaskExecutor envioImediatoExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("envio-imediato-");
        executor.setTaskDecorator(copiarMdc());
        executor.setRejectedExecutionHandler((tarefa, pool) ->
                log.warn("Envio imediato descartado (executor cheio); o scheduler envia no próximo ciclo"));
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }

    static TaskDecorator copiarMdc() {
        return tarefa -> {
            Map<String, String> contexto = MDC.getCopyOfContextMap();
            return () -> {
                Map<String, String> anterior = MDC.getCopyOfContextMap();
                if (contexto != null) {
                    MDC.setContextMap(contexto);
                }
                try {
                    tarefa.run();
                } finally {
                    if (anterior != null) {
                        MDC.setContextMap(anterior);
                    } else {
                        MDC.clear();
                    }
                }
            };
        };
    }
}
